package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.BangladeshDestinations
import com.example.model.EmergencyCorridor
import com.example.model.GeoPointData
import com.example.model.LaneResponder
import com.example.model.VehicleType
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

@Composable
fun CorridorOsmMap(
    modifier: Modifier = Modifier,
    centerPoint: GeoPointData?,
    originPoint: GeoPointData? = null,
    destinationPoint: GeoPointData? = null,
    destinationLabel: String = "Destination",
    routePoints: List<GeoPointData> = emptyList(),
    activeCorridors: List<EmergencyCorridor> = emptyList(),
    selectedCorridorId: String? = null,
    laneResponders: List<LaneResponder> = emptyList(),
    matchedOfficerIds: Set<String> = emptySet(),
    dutyPostPoint: GeoPointData? = null,
    dutyPostLabel: String = "My Duty Lane Post",
    zoomLevel: Double = 13.5,
    onMapTap: ((Double, Double) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = "AutoCorridorBD/2.0"
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            controller.setZoom(zoomLevel)
            val initial = centerPoint ?: GeoPointData(23.7508, 90.3935) // Dhaka center default
            controller.setCenter(GeoPoint(initial.lat, initial.lng))
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { mapView },
        update = { view ->
            view.overlays.clear()

            if (onMapTap != null) {
                val tapOverlay = MapEventsOverlay(object : MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                        if (p != null) {
                            onMapTap(p.latitude, p.longitude)
                        }
                        return true
                    }

                    override fun longPressHelper(p: GeoPoint?): Boolean = false
                })
                view.overlays.add(tapOverlay)
            }

            // Driver route preview or active driver route
            if (routePoints.size >= 2) {
                val polyline = Polyline().apply {
                    setPoints(routePoints.map { GeoPoint(it.lat, it.lng) })
                    outlinePaint.color = AndroidColor.parseColor("#10B981")
                    outlinePaint.strokeWidth = 11f
                }
                view.overlays.add(polyline)
            }

            if (originPoint != null) {
                val originMarker = Marker(view).apply {
                    position = GeoPoint(originPoint.lat, originPoint.lng)
                    title = "Current Location"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                view.overlays.add(originMarker)
            }

            if (destinationPoint != null) {
                val destMarker = Marker(view).apply {
                    position = GeoPoint(destinationPoint.lat, destinationPoint.lng)
                    title = destinationLabel
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                view.overlays.add(destMarker)
            }

            // On-duty Lane Officers visible on map (highlighted when auto-matched to route)
            laneResponders.forEach { officer ->
                val isConnected = officer.userId in matchedOfficerIds || officer.id in matchedOfficerIds
                val officerMarker = Marker(view).apply {
                    position = GeoPoint(officer.lat, officer.lng)
                    title = if (isConnected) {
                        "AUTO-CONNECTED: ${officer.officerName}"
                    } else {
                        "Lane Officer: ${officer.officerName}"
                    }
                    snippet = if (isConnected) {
                        "${officer.postName} • On your lane"
                    } else {
                        "${officer.postName} • On Duty"
                    }
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    if (isConnected) showInfoWindow()
                }
                view.overlays.add(officerMarker)
            }

            // Logged-in Lane Officer's own pinned duty post
            if (dutyPostPoint != null) {
                val postMarker = Marker(view).apply {
                    position = GeoPoint(dutyPostPoint.lat, dutyPostPoint.lng)
                    title = "My Duty Lane: $dutyPostLabel"
                    snippet = "Tap anywhere on map to move duty post"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    if (activeCorridors.isEmpty()) showInfoWindow()
                }
                view.overlays.add(postMarker)
            }

            // Active corridors for Corridor Control map
            activeCorridors.forEach { corridor ->
                val isSelected = corridor.id == selectedCorridorId
                val decoded = BangladeshDestinations.decodeCompactPolyline(corridor.routePolyline)
                if (decoded.size >= 2) {
                    val line = Polyline().apply {
                        setPoints(decoded.map { GeoPoint(it.lat, it.lng) })
                        outlinePaint.color = if (isSelected) {
                            AndroidColor.parseColor("#EF4444")
                        } else {
                            AndroidColor.parseColor("#10B981")
                        }
                        outlinePaint.strokeWidth = if (isSelected) 12f else 8f
                    }
                    view.overlays.add(line)
                }

                val vehicleMarker = Marker(view).apply {
                    position = GeoPoint(corridor.currentLat, corridor.currentLng)
                    val prefix = if (corridor.vehicleEnum() == VehicleType.AMBULANCE) "Ambulance" else "Fire"
                    title = "$prefix ${corridor.vehicleLabel} • ${corridor.etaMinutes} min"
                    snippet = "${corridor.destinationName} (${corridor.distanceKm} km)"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    if (isSelected) showInfoWindow()
                }
                view.overlays.add(vehicleMarker)

                val targetMarker = Marker(view).apply {
                    position = GeoPoint(corridor.destLat, corridor.destLng)
                    title = corridor.destinationName
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                }
                view.overlays.add(targetMarker)
            }

            if (centerPoint != null) {
                view.controller.animateTo(GeoPoint(centerPoint.lat, centerPoint.lng))
            }
            view.invalidate()
        }
    )
}
