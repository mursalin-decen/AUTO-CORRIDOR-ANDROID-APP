package com.example.data

import com.example.model.GeoPointData
import com.example.model.PlaceSuggestion
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object BangladeshDestinations {

    const val LANE_MATCH_THRESHOLD_KM = 0.65

    val cachedPlaces: List<PlaceSuggestion> = listOf(
        // Dhaka Hospitals & Medical Hubs
        PlaceSuggestion("Dhaka Medical College Hospital (DMCH)", "Dhaka", "Hospital", 23.7259, 90.3976),
        PlaceSuggestion("Bangabandhu Sheikh Mujib Medical University (PG)", "Dhaka", "Hospital", 23.7393, 90.3958),
        PlaceSuggestion("National Heart Foundation Hospital", "Mirpur, Dhaka", "Hospital", 23.8054, 90.3612),
        PlaceSuggestion("Kurmitola General Hospital", "Cantonment, Dhaka", "Hospital", 23.8213, 90.4109),
        PlaceSuggestion("Square Hospital", "Panthapath, Dhaka", "Hospital", 23.7529, 90.3816),
        PlaceSuggestion("Evercare Hospital Dhaka", "Bashundhara, Dhaka", "Hospital", 23.8103, 90.4312),
        PlaceSuggestion("United Hospital", "Gulshan 2, Dhaka", "Hospital", 23.8047, 90.4158),
        PlaceSuggestion("Dhaka Shishu (Children) Hospital", "Sher-e-Bangla Nagar, Dhaka", "Hospital", 23.7734, 90.3694),
        PlaceSuggestion("National Institute of Traumatology (NITOR / Pongu)", "Agargaon, Dhaka", "Hospital", 23.7725, 90.3688),
        PlaceSuggestion("Mugda Medical College & Hospital", "Mugda, Dhaka", "Hospital", 23.7318, 90.4310),
        PlaceSuggestion("Shaheed Suhrawardy Medical College Hospital", "Sher-e-Bangla Nagar, Dhaka", "Hospital", 23.7695, 90.3712),
        PlaceSuggestion("Enam Medical College & Hospital", "Savar, Dhaka", "Hospital", 23.8453, 90.2564),
        PlaceSuggestion("Fire Service & Civil Defence HQ", "Siddique Bazar, Dhaka", "Fire Station", 23.7267, 90.4058),

        // Key Dhaka Traffic Intersections
        PlaceSuggestion("Shahbagh Intersection", "Dhaka", "Intersection", 23.7389, 90.3956),
        PlaceSuggestion("Farmgate Overpass", "Dhaka", "Intersection", 23.7561, 90.3872),
        PlaceSuggestion("Mohakhali Flyover / Amtoli", "Dhaka", "Intersection", 23.7782, 90.3982),
        PlaceSuggestion("Jatrabari Intersection", "Dhaka", "Intersection", 23.7104, 90.4349),
        PlaceSuggestion("Uttara Azampur / House Building", "Dhaka", "Intersection", 23.8679, 90.4002),
        PlaceSuggestion("Mirpur 10 Roundabout", "Dhaka", "Intersection", 23.8069, 90.3687),
        PlaceSuggestion("Motijheel Shapla Chattar", "Dhaka", "Intersection", 23.7273, 90.4215),

        // Chattogram & Cox's Bazar
        PlaceSuggestion("Chittagong Medical College Hospital (CMCH)", "Chattogram", "Hospital", 22.3596, 91.8306),
        PlaceSuggestion("Evercare Hospital Chattogram", "Anannya, Chattogram", "Hospital", 22.3936, 91.8559),
        PlaceSuggestion("GEC Circle", "Chattogram", "Intersection", 22.3591, 91.8215),
        PlaceSuggestion("Agrabad Fire Station", "Chattogram", "Fire Station", 22.3264, 91.8123),
        PlaceSuggestion("250 Bed District Sadar Hospital", "Cox's Bazar", "Hospital", 21.4395, 91.9765),

        // Nationwide Divisional Medical Hubs
        PlaceSuggestion("Sylhet MAG Osmani Medical College Hospital", "Sylhet", "Hospital", 24.8994, 91.8529),
        PlaceSuggestion("Rajshahi Medical College Hospital (RMCH)", "Rajshahi", "Hospital", 24.3721, 88.5877),
        PlaceSuggestion("Khulna Medical College Hospital", "Khulna", "Hospital", 22.8286, 89.5382),
        PlaceSuggestion("Mymensingh Medical College Hospital", "Mymensingh", "Hospital", 24.7419, 90.4086),
        PlaceSuggestion("Rangpur Medical College Hospital", "Rangpur", "Hospital", 25.7667, 89.2345),
        PlaceSuggestion("Sher-e-Bangla Medical College Hospital", "Barishal", "Hospital", 22.6859, 90.3612),
        PlaceSuggestion("Cumilla Medical College Hospital", "Cumilla", "Hospital", 23.4526, 91.2044),
        PlaceSuggestion("Shaheed Ziaur Rahman Medical College Hospital", "Bogura", "Hospital", 24.8285, 89.3541)
    )

    fun filterLocal(query: String): List<PlaceSuggestion> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return cachedPlaces.take(8)
        return cachedPlaces.filter {
            it.name.contains(trimmed, ignoreCase = true) ||
                it.district.contains(trimmed, ignoreCase = true) ||
                it.category.contains(trimmed, ignoreCase = true)
        }
    }

    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2.0)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }

    /**
     * Computes minimum perpendicular distance in kilometers from a roadside lane post
     * (pointLat, pointLng) to any segment of the emergency route polyline.
     */
    fun distanceToRouteKm(
        pointLat: Double,
        pointLng: Double,
        routePoints: List<GeoPointData>
    ): Double {
        if (routePoints.isEmpty()) return Double.MAX_VALUE
        if (routePoints.size == 1) {
            return haversineKm(pointLat, pointLng, routePoints[0].lat, routePoints[0].lng)
        }
        var minDist = Double.MAX_VALUE
        for (i in 0 until routePoints.lastIndex) {
            val d = distancePointToSegmentKm(
                pLat = pointLat,
                pLng = pointLng,
                aLat = routePoints[i].lat,
                aLng = routePoints[i].lng,
                bLat = routePoints[i + 1].lat,
                bLng = routePoints[i + 1].lng
            )
            minDist = min(minDist, d)
        }
        return minDist
    }

    private fun distancePointToSegmentKm(
        pLat: Double,
        pLng: Double,
        aLat: Double,
        aLng: Double,
        bLat: Double,
        bLng: Double
    ): Double {
        val refLatRad = Math.toRadians((aLat + bLat) / 2.0)
        val kmPerDegLat = 111.32
        val kmPerDegLng = 111.32 * cos(refLatRad).coerceAtLeast(0.01)

        val ax = 0.0
        val ay = 0.0
        val bx = (bLng - aLng) * kmPerDegLng
        val by = (bLat - aLat) * kmPerDegLat
        val px = (pLng - aLng) * kmPerDegLng
        val py = (pLat - aLat) * kmPerDegLat

        val abLenSq = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
        if (abLenSq <= 1e-9) {
            return sqrt(px * px + py * py)
        }
        val t = (((px - ax) * (bx - ax) + (py - ay) * (by - ay)) / abLenSq).coerceIn(0.0, 1.0)
        val projX = ax + t * (bx - ax)
        val projY = ay + t * (by - ay)
        val dx = px - projX
        val dy = py - projY
        return sqrt(dx * dx + dy * dy)
    }

    fun encodeCompactPolyline(points: List<GeoPointData>, maxPoints: Int = 90): String {
        if (points.isEmpty()) return ""
        val sampled = if (points.size <= maxPoints) {
            points
        } else {
            val step = (points.size - 1).toDouble() / (maxPoints - 1)
            (0 until maxPoints).map { idx ->
                points[(idx * step).roundToInt().coerceIn(0, points.lastIndex)]
            }
        }
        return sampled.joinToString(";") { pt ->
            String.format(Locale.US, "%.5f,%.5f", pt.lat, pt.lng)
        }
    }

    fun decodeCompactPolyline(raw: String): List<GeoPointData> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { pair ->
            val parts = pair.split(",")
            if (parts.size != 2) return@mapNotNull null
            val lat = parts[0].toDoubleOrNull() ?: return@mapNotNull null
            val lng = parts[1].toDoubleOrNull() ?: return@mapNotNull null
            GeoPointData(lat, lng)
        }
    }
}
