package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BangladeshDestinations
import com.example.model.CorridorStatus
import com.example.model.EmergencyCorridor
import com.example.model.GeoPointData
import com.example.model.LaneResponder
import com.example.model.MatchedLaneOfficer
import com.example.model.PlaceSuggestion
import com.example.model.UiState
import com.example.model.VehicleType
import com.example.ui.components.CorridorOsmMap
import com.example.ui.theme.BengaliFontFamily
import com.example.ui.theme.CorridorEmerald
import com.example.ui.theme.CorridorEmeraldBright
import com.example.ui.theme.EmergencyCrimson
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.DriverUiState
import java.util.Locale

@Composable
fun DriverScreen(
    state: DriverUiState,
    driverHistory: UiState<List<EmergencyCorridor>>,
    matchedLaneOfficers: List<MatchedLaneOfficer>,
    onDutyLaneResponders: List<LaneResponder>,
    onRequestLocationPermission: () -> Unit,
    onRefreshGps: () -> Unit,
    onUseQuickBdOrigin: (PlaceSuggestion) -> Unit,
    onSelectVehicleType: (VehicleType) -> Unit,
    onVehicleLabelChange: (String) -> Unit,
    onDestinationQueryChange: (String) -> Unit,
    onSelectDestination: (PlaceSuggestion) -> Unit,
    onMapPinDestination: (Double, Double) -> Unit,
    onToggleSimulation: (Boolean) -> Unit,
    onStartCorridor: () -> Unit,
    onEndCorridor: () -> Unit,
    onDismissError: () -> Unit
) {
    var showSuggestions by remember { mutableStateOf(false) }
    val isTripActive = state.activeCorridorId != null
    val matchedOfficerIds = remember(matchedLaneOfficers) {
        matchedLaneOfficers.map { it.responder.userId }.toSet()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 720.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Error / AI warning banners (transparent error propagation)
            AnimatedVisibility(visible = state.errorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss error")
                        }
                    }
                }
            }

            AnimatedVisibility(visible = state.aiErrorMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Gemini AI Alert Notice: ${state.aiErrorMessage}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Safety Simulation Mode prominent indicator when enabled
            AnimatedVisibility(visible = state.isSimulatingRoute) {
                Surface(
                    color = WarningAmber,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.DirectionsRun,
                            contentDescription = null,
                            tint = Color.White
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SAFETY SIMULATION MODE — Testing movement along OSRM route",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }

            // Step 1: Auto GPS Origin + Vehicle Unit
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GpsFixed,
                                contentDescription = "GPS status",
                                tint = if (state.originPoint != null) CorridorEmeraldBright else WarningAmber
                            )
                            Text(
                                text = "1. Auto Location (From)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (!state.hasLocationPermission) {
                            OutlinedButton(
                                onClick = onRequestLocationPermission,
                                modifier = Modifier.testTag("grant_gps_button")
                            ) {
                                Text("Enable GPS")
                            }
                        } else {
                            IconButton(
                                onClick = onRefreshGps,
                                enabled = !isTripActive && !state.isResolvingOrigin,
                                modifier = Modifier.testTag("refresh_gps_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Refresh GPS location")
                            }
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.originName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (state.originPoint != null) {
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "GPS Locked: %.4f, %.4f",
                                            state.originPoint.lat,
                                            state.originPoint.lng
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CorridorEmerald
                                    )
                                }
                            }
                            if (state.isResolvingOrigin) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                    }

                    // Helpful quick BD origin chip if GPS is outside Bangladesh (e.g. emulator default Mountain View)
                    val originOutOfBd = state.originPoint == null ||
                        state.originPoint.lat !in 20.0..27.0 ||
                        state.originPoint.lng !in 88.0..93.0
                    if (originOutOfBd && !isTripActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BD Test Origin:",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val farmgate = BangladeshDestinations.cachedPlaces.first { it.name.contains("Farmgate") }
                            val gec = BangladeshDestinations.cachedPlaces.first { it.name.contains("GEC") }
                            FilterChip(
                                selected = state.originPoint?.lat == farmgate.lat,
                                onClick = { onUseQuickBdOrigin(farmgate) },
                                label = { Text("Farmgate, Dhaka") }
                            )
                            FilterChip(
                                selected = state.originPoint?.lat == gec.lat,
                                onClick = { onUseQuickBdOrigin(gec) },
                                label = { Text("GEC Circle, Ctg") }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VehicleType.entries.forEach { type ->
                            FilterChip(
                                selected = state.vehicleType == type,
                                onClick = { if (!isTripActive) onSelectVehicleType(type) },
                                enabled = !isTripActive,
                                label = { Text(type.label) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (type == VehicleType.AMBULANCE) {
                                            Icons.Filled.LocalHospital
                                        } else {
                                            Icons.Filled.LocalFireDepartment
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = state.vehicleLabel,
                        onValueChange = onVehicleLabelChange,
                        enabled = !isTripActive,
                        singleLine = true,
                        label = { Text("Vehicle Callsign / Reg No.") },
                        placeholder = { Text("e.g. Amb-102 or Dhaka-CHA-19") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vehicle_label_input"),
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            }

            // Step 2: Smart Destination Lookup (To)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Place,
                            contentDescription = null,
                            tint = EmergencyCrimson
                        )
                        Text(
                            text = "2. Smart Destination (To)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedTextField(
                        value = state.destinationQuery,
                        onValueChange = {
                            showSuggestions = true
                            onDestinationQueryChange(it)
                        },
                        enabled = !isTripActive,
                        singleLine = true,
                        label = { Text("Search hospital, area, or junction in Bangladesh") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.isSearchingPlaces) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else if (state.destinationQuery.isNotEmpty() && !isTripActive) {
                                IconButton(onClick = {
                                    showSuggestions = true
                                    onDestinationQueryChange("")
                                }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear destination")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("destination_search_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    if (!isTripActive) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BangladeshDestinations.cachedPlaces.take(5).forEach { place ->
                                FilterChip(
                                    selected = state.selectedDestination?.name == place.name,
                                    onClick = {
                                        showSuggestions = false
                                        onSelectDestination(place)
                                    },
                                    label = {
                                        Text(
                                            text = place.name.substringBefore("(").trim(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (showSuggestions && !isTripActive && state.suggestions.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                state.suggestions.take(5).forEachIndexed { idx, suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .clickable {
                                                showSuggestions = false
                                                onSelectDestination(suggestion)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Place,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = suggestion.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${suggestion.category} • ${suggestion.district}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (idx < state.suggestions.take(5).lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = if (isTripActive) {
                            "Live corridor route active"
                        } else {
                            "Tip: You can also tap anywhere on the map below to pin your destination."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live OpenStreetMap + OSRM Route Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(225.dp)
                            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    ) {
                        val mapCenter = state.originPoint
                            ?: state.selectedDestination?.let { GeoPointData(it.lat, it.lng) }
                            ?: GeoPointData(23.7508, 90.3935)
                        CorridorOsmMap(
                            modifier = Modifier.fillMaxSize(),
                            centerPoint = mapCenter,
                            originPoint = state.originPoint,
                            destinationPoint = state.selectedDestination?.let { GeoPointData(it.lat, it.lng) },
                            destinationLabel = state.selectedDestination?.name ?: "Destination",
                            routePoints = state.routePreview?.points.orEmpty(),
                            laneResponders = onDutyLaneResponders,
                            matchedOfficerIds = matchedOfficerIds,
                            onMapTap = if (!isTripActive) {
                                { lat, lng ->
                                    showSuggestions = false
                                    onMapPinDestination(lat, lng)
                                }
                            } else {
                                null
                            }
                        )

                        if (state.isComputingRoute) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                            )
                        }
                    }

                    if (state.routePreview != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Route,
                                    contentDescription = null,
                                    tint = CorridorEmerald
                                )
                                Column {
                                    Text(
                                        text = "${state.routePreview.distanceKm} km • ${state.routePreview.etaMinutes} min ETA",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = state.routePreview.roadSummary,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                color = if (state.routePreview.isOsrmLive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (state.routePreview.isOsrmLive) "OSRM Live" else "Offline Est.",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Auto-Connected Lane Officers Card (Driver <-> Roadside Police along exact lane)
            if (state.routePreview != null || isTripActive || onDutyLaneResponders.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (matchedLaneOfficers.isNotEmpty()) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(
                        width = if (matchedLaneOfficers.isNotEmpty()) 1.5.dp else 1.dp,
                        color = if (matchedLaneOfficers.isNotEmpty()) {
                            CorridorEmerald
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.40f)
                        }
                    ),
                    modifier = Modifier.testTag("driver_lane_officers_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Hub,
                                    contentDescription = null,
                                    tint = CorridorEmerald
                                )
                                Column {
                                    Text(
                                        text = if (matchedLaneOfficers.isNotEmpty()) {
                                            "${matchedLaneOfficers.size} Lane Officer(s) Auto-Connected"
                                        } else {
                                            "Auto Lane Connection"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "আপনার রুটের সামনের লেনের অফিসারদের সাথে অটো কানেক্ট",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = BengaliFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                color = if (matchedLaneOfficers.isNotEmpty()) CorridorEmerald else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (matchedLaneOfficers.isNotEmpty()) "CONNECTED" else "${onDutyLaneResponders.size} Online",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (matchedLaneOfficers.isNotEmpty()) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (matchedLaneOfficers.isEmpty()) {
                            Text(
                                text = if (state.routePreview == null) {
                                    "Select a destination to match on-duty Traffic Lane Officers standing along your route."
                                } else {
                                    "Scanning ${onDutyLaneResponders.size} active roadside post(s). Any officer stationed within 650m of your lane connects automatically."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            matchedLaneOfficers.forEach { matched ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Surface(
                                            color = CorridorEmerald.copy(alpha = 0.14f),
                                            shape = CircleShape
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.VerifiedUser,
                                                contentDescription = null,
                                                tint = CorridorEmerald,
                                                modifier = Modifier
                                                    .padding(8.dp)
                                                    .size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = matched.responder.officerName,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = matched.responder.postName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = "${matched.distanceFromVehicleKm} km ahead",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = EmergencyCrimson,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${matched.distanceToLaneMeters}m from lane",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CorridorEmerald
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Primary Action CTA or Active Telemetry HUD
            if (!isTripActive) {
                Button(
                    onClick = onStartCorridor,
                    enabled = !state.isStartingTrip && state.originPoint != null && state.selectedDestination != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("start_corridor_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmergencyCrimson,
                        contentColor = Color.White
                    )
                ) {
                    if (state.isStartingTrip) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Generating Bengali AI Alert & Starting...")
                    } else {
                        Icon(Icons.Filled.Emergency, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Start Emergency Corridor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.5.dp, EmergencyCrimson)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Emergency,
                                    contentDescription = null,
                                    tint = EmergencyCrimson
                                )
                                Text(
                                    text = "LIVE CORRIDOR ACTIVE",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EmergencyCrimson
                                )
                            }
                            Surface(
                                color = CorridorEmerald,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "Sync #${state.syncCount} • 5s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (state.latestBengaliAlert.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Broadcast Bengali Alert (Gemini AI)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CorridorEmerald
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = state.latestBengaliAlert,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontFamily = BengaliFontFamily,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Road Test Simulation",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Move along OSRM route every 5s when stationary",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.isSimulatingRoute,
                                onCheckedChange = onToggleSimulation,
                                modifier = Modifier.testTag("simulation_mode_switch")
                            )
                        }

                        Button(
                            onClick = onEndCorridor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("end_corridor_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CorridorEmerald,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Complete & Clear Corridor",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Recent Driver Trips
            if (driverHistory is UiState.Success && driverHistory.data.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null)
                            Text(
                                text = "Recent Corridor Trips",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        driverHistory.data.take(3).forEach { trip ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = trip.destinationName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${trip.vehicleLabel} • ${trip.originName}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    color = if (trip.statusEnum() == CorridorStatus.ACTIVE) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = trip.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
