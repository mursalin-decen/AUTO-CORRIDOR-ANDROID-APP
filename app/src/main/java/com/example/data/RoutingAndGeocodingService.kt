package com.example.data

import android.util.Log
import com.example.model.GeoPointData
import com.example.model.PlaceSuggestion
import com.example.model.RouteComputation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

private const val ROUTING_TAG = "RoutingGeocoding"

class RoutingAndGeocodingService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun searchBangladeshPlaces(query: String): List<PlaceSuggestion> = withContext(Dispatchers.IO) {
        val localMatches = BangladeshDestinations.filterLocal(query)
        val trimmed = query.trim()
        if (trimmed.length < 3) {
            return@withContext localMatches
        }

        val remoteMatches = try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://nominatim.openstreetmap.org/search?q=$encoded&countrycodes=bd&format=jsonv2&limit=6&addressdetails=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AutoCorridorBD/2.0 (emergency-corridor-android)")
                .header("Accept-Language", "en,bn")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(ROUTING_TAG, "Nominatim search HTTP ${response.code}")
                    emptyList()
                } else {
                    val body = response.body?.string().orEmpty()
                    parseNominatimResults(body)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(ROUTING_TAG, "Nominatim search failed: ${e.message}")
            emptyList()
        }

        (localMatches + remoteMatches)
            .distinctBy { "${it.name.lowercase()}_${(it.lat * 1000).roundToInt()}" }
            .take(10)
    }

    suspend fun reverseGeocode(lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        try {
            val url = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/reverse?lat=%.6f&lon=%.6f&format=jsonv2",
                lat,
                lng
            )
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AutoCorridorBD/2.0 (emergency-corridor-android)")
                .header("Accept-Language", "en,bn")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext formatCoordsFallback(lat, lng)
                }
                val body = response.body?.string().orEmpty()
                val json = JSONObject(body)
                val address = json.optJSONObject("address")
                val road = address?.optString("road").orEmpty()
                val suburb = address?.optString("suburb").orEmpty()
                    .ifBlank { address?.optString("neighbourhood").orEmpty() }
                val city = address?.optString("city").orEmpty()
                    .ifBlank { address?.optString("town").orEmpty() }
                    .ifBlank { address?.optString("district").orEmpty() }

                val parts = listOf(road, suburb, city).filter { it.isNotBlank() }
                if (parts.isNotEmpty()) {
                    parts.joinToString(", ").take(120)
                } else {
                    json.optString("display_name").take(120).ifBlank { formatCoordsFallback(lat, lng) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(ROUTING_TAG, "Reverse geocode failed: ${e.message}")
            formatCoordsFallback(lat, lng)
        }
    }

    suspend fun computeRoute(
        fromLat: Double,
        fromLng: Double,
        toLat: Double,
        toLng: Double
    ): RouteComputation = withContext(Dispatchers.IO) {
        try {
            val url = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
                fromLng,
                fromLat,
                toLng,
                toLat
            )
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AutoCorridorBD/2.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val parsed = parseOsrmResponse(body)
                    if (parsed != null) return@withContext parsed
                } else {
                    Log.w(ROUTING_TAG, "OSRM route HTTP ${response.code}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(ROUTING_TAG, "OSRM route failed, using straight-line estimate: ${e.message}")
        }

        // Offline / unreachable fallback
        val directKm = BangladeshDestinations.haversineKm(fromLat, fromLng, toLat, toLng)
        val estimatedRoadKm = (directKm * 1.25).coerceAtLeast(0.1)
        val etaMin = max(1, (estimatedRoadKm / 0.55).roundToInt())
        val fallbackPoints = listOf(GeoPointData(fromLat, fromLng), GeoPointData(toLat, toLng))
        RouteComputation(
            distanceKm = (estimatedRoadKm * 10.0).roundToInt() / 10.0,
            etaMinutes = etaMin,
            roadSummary = "Direct corridor estimate (offline)",
            points = fallbackPoints,
            encodedPolyline = BangladeshDestinations.encodeCompactPolyline(fallbackPoints),
            isOsrmLive = false
        )
    }

    private fun parseNominatimResults(rawJson: String): List<PlaceSuggestion> {
        if (rawJson.isBlank()) return emptyList()
        val array = JSONArray(rawJson)
        return (0 until array.length()).mapNotNull { idx ->
            val obj = array.optJSONObject(idx) ?: return@mapNotNull null
            val lat = obj.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
            val lng = obj.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
            val displayName = obj.optString("display_name")
            val primary = obj.optString("name").ifBlank {
                displayName.substringBefore(",").trim()
            }
            val address = obj.optJSONObject("address")
            val district = address?.optString("state_district").orEmpty()
                .ifBlank { address?.optString("city").orEmpty() }
                .ifBlank { address?.optString("county").orEmpty() }
                .ifBlank { "Bangladesh" }
            val type = obj.optString("type").replace('_', ' ').replaceFirstChar { it.uppercase() }
                .ifBlank { "Location" }
            PlaceSuggestion(
                name = primary.take(100),
                district = district.take(40),
                category = type.take(24),
                lat = lat,
                lng = lng
            )
        }
    }

    private fun parseOsrmResponse(rawJson: String): RouteComputation? {
        if (rawJson.isBlank()) return null
        val root = JSONObject(rawJson)
        if (root.optString("code") != "Ok") return null
        val routes = root.optJSONArray("routes") ?: return null
        if (routes.length() == 0) return null

        val route = routes.getJSONObject(0)
        val distanceMeters = route.optDouble("distance", 0.0)
        val durationSeconds = route.optDouble("duration", 0.0)
        val distanceKm = ((distanceMeters / 1000.0) * 10.0).roundToInt() / 10.0
        val etaMinutes = max(1, (durationSeconds / 60.0).roundToInt())

        val geometry = route.optJSONObject("geometry") ?: return null
        val coords = geometry.optJSONArray("coordinates") ?: return null
        val points = (0 until coords.length()).mapNotNull { i ->
            val pair = coords.optJSONArray(i) ?: return@mapNotNull null
            if (pair.length() < 2) return@mapNotNull null
            GeoPointData(lat = pair.getDouble(1), lng = pair.getDouble(0))
        }

        val roadNames = mutableListOf<String>()
        val legs = route.optJSONArray("legs")
        if (legs != null && legs.length() > 0) {
            val steps = legs.getJSONObject(0).optJSONArray("steps")
            if (steps != null) {
                for (i in 0 until steps.length()) {
                    val name = steps.getJSONObject(i).optString("name").trim()
                    if (name.isNotBlank() && name != roadNames.lastOrNull()) {
                        roadNames.add(name)
                    }
                    if (roadNames.size >= 4) break
                }
            }
        }
        val summary = if (roadNames.isNotEmpty()) {
            roadNames.joinToString(" → ").take(190)
        } else {
            "OSRM Emergency Corridor Route"
        }

        return RouteComputation(
            distanceKm = distanceKm,
            etaMinutes = etaMinutes,
            roadSummary = summary,
            points = points,
            encodedPolyline = BangladeshDestinations.encodeCompactPolyline(points),
            isOsrmLive = true
        )
    }

    private fun formatCoordsFallback(lat: Double, lng: Double): String =
        String.format(Locale.US, "GPS %.4f, %.4f", lat, lng)
}
