package com.example.ui.screens

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BangladeshDestinations
import com.example.location.TtsVoiceStatus
import com.example.model.GeoPointData
import com.example.model.LaneResponder
import com.example.model.MatchedLaneCorridor
import com.example.model.UiState
import com.example.model.VehicleType
import com.example.ui.components.CorridorOsmMap
import com.example.ui.theme.BengaliFontFamily
import com.example.ui.theme.CorridorEmerald
import com.example.ui.theme.CorridorEmeraldBright
import com.example.ui.theme.EmergencyCrimson
import com.example.viewmodel.ResponderUiState
import java.util.Locale

@Composable
fun CorridorControlScreen(
    matchedCorridorsState: UiState<List<MatchedLaneCorridor>>,
    onDutyResponders: List<LaneResponder>,
    responderState: ResponderUiState,
    ttsStatus: TtsVoiceStatus,
    onToggleActiveDuty: (Boolean) -> Unit,
    onToggleLaneOnlyMode: (Boolean) -> Unit,
    onRadiusChange: (Long) -> Unit,
    onSetDutyLanePost: (Double, Double, String?) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onSelectCorridor: (String) -> Unit,
    onSpeakAlert: (String) -> Unit
) {
    val context = LocalContext.current
    val radiusOptions = listOf(0L to "All BD", 2L to "2 km", 3L to "3 km", 5L to "5 km", 10L to "10 km")
    var lastSpokenKey by remember { mutableStateOf<String?>(null) }

    val visibleCorridors = (matchedCorridorsState as? UiState.Success)?.data.orEmpty()
    val onMyLaneCount = visibleCorridors.count { it.isOnMyLane }

    // Automatically speak Bengali TTS + pulse haptic alert whenever a corridor matches this lane (or updates)
    LaunchedEffect(visibleCorridors, responderState.ttsEnabled) {
        val priorityCorridor = visibleCorridors.firstOrNull { it.isOnMyLane } ?: visibleCorridors.firstOrNull()
            ?: return@LaunchedEffect
        val alertKey = "${priorityCorridor.corridor.id}:${priorityCorridor.isOnMyLane}:${priorityCorridor.corridor.bengaliAlert}"
        if (alertKey != lastSpokenKey && priorityCorridor.corridor.bengaliAlert.isNotBlank()) {
            lastSpokenKey = alertKey
            if (priorityCorridor.isOnMyLane) {
                triggerSubtlePulse(context)
            }
            if (responderState.ttsEnabled) {
                val prefix = if (priorityCorridor.isOnMyLane) "জরুরি! আপনার লেনে গাড়ি আসছে। " else ""
                onSpeakAlert(prefix + priorityCorridor.corridor.bengaliAlert)
            }
        }
    }

    val selectedCorridor = visibleCorridors.firstOrNull { it.corridor.id == responderState.selectedCorridorId }
        ?: visibleCorridors.firstOrNull()

    val mapCenter = selectedCorridor?.let { GeoPointData(it.corridor.currentLat, it.corridor.currentLng) }
        ?: responderState.responderLocation
        ?: GeoPointData(23.7508, 90.3935)

    val bdQuickPosts = remember {
        BangladeshDestinations.cachedPlaces.filter {
            it.name.contains("Shahbagh") ||
                it.name.contains("Farmgate") ||
                it.name.contains("Mohakhali") ||
                it.name.contains("GEC")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 720.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Duty Lane Station + Auto-Connect Controls
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(
                        width = if (onMyLaneCount > 0) 2.dp else 1.dp,
                        color = if (onMyLaneCount > 0) EmergencyCrimson else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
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
                                    imageVector = if (onMyLaneCount > 0) Icons.Filled.Hub else Icons.Filled.Radar,
                                    contentDescription = null,
                                    tint = if (onMyLaneCount > 0) EmergencyCrimson else CorridorEmeraldBright
                                )
                                Column {
                                    Text(
                                        text = if (onMyLaneCount > 0) {
                                            "$onMyLaneCount Vehicle(s) On Your Lane!"
                                        } else {
                                            "Duty Lane Station"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (onMyLaneCount > 0) EmergencyCrimson else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = responderState.postName,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (responderState.activeDuty) "On Duty" else "Paused",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (responderState.activeDuty) CorridorEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Switch(
                                    checked = responderState.activeDuty,
                                    onCheckedChange = onToggleActiveDuty,
                                    modifier = Modifier.testTag("active_duty_switch")
                                )
                            }
                        }

                        // Quick BD Lane Post presets (helpful on emulator or quick intersection switch)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Quick Post:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            bdQuickPosts.forEach { place ->
                                FilterChip(
                                    selected = responderState.postName.contains(place.name.substringBefore(" ")),
                                    onClick = { onSetDutyLanePost(place.lat, place.lng, place.name) },
                                    label = { Text(place.name.substringBefore(" ")) }
                                )
                            }
                        }

                        // Lane Match Filter + Radius Chips
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = responderState.laneOnlyMode,
                                onClick = { onToggleLaneOnlyMode(!responderState.laneOnlyMode) },
                                label = { Text("My Lane Only ($onMyLaneCount)") },
                                modifier = Modifier.testTag("lane_only_filter_chip")
                            )
                            radiusOptions.forEach { (km, label) ->
                                FilterChip(
                                    selected = !responderState.laneOnlyMode && responderState.radiusFilterKm == km,
                                    onClick = { onRadiusChange(km) },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val ttsLabel = when (ttsStatus) {
                                TtsVoiceStatus.READY_BENGALI -> "Bangla Voice (bn-BD) • ${onDutyResponders.size} post(s) online"
                                TtsVoiceStatus.READY_DEFAULT_LOCALE -> "Voice Ready • ${onDutyResponders.size} post(s) online"
                                TtsVoiceStatus.INITIALIZING -> "Starting Voice Engine..."
                                TtsVoiceStatus.UNAVAILABLE -> "TTS unavailable on device"
                            }
                            Text(
                                text = ttsLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (responderState.ttsEnabled) {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    },
                                    contentDescription = "Voice alert status",
                                    tint = if (responderState.ttsEnabled) CorridorEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Switch(
                                    checked = responderState.ttsEnabled,
                                    onCheckedChange = onToggleTts,
                                    modifier = Modifier.testTag("tts_toggle_switch")
                                )
                            }
                        }
                    }
                }

                // Live Corridor Map (tap anywhere to pin officer's duty lane post)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(230.dp)
                                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        ) {
                            CorridorOsmMap(
                                modifier = Modifier.fillMaxSize(),
                                centerPoint = mapCenter,
                                activeCorridors = visibleCorridors.map { it.corridor },
                                selectedCorridorId = selectedCorridor?.corridor?.id,
                                dutyPostPoint = responderState.responderLocation,
                                dutyPostLabel = responderState.postName,
                                zoomLevel = 13.0,
                                onMapTap = { lat, lng -> onSetDutyLanePost(lat, lng, null) }
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "TAP MAP TO SET DUTY LANE POST",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CorridorEmeraldBright,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        when (matchedCorridorsState) {
            is UiState.Loading -> {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text("Connecting to live emergency corridors...")
                    }
                }
            }

            is UiState.Error -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(matchedCorridorsState.message)
                        }
                    }
                }
            }

            is UiState.Success -> {
                if (visibleCorridors.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_corridor_empty_1797164666428),
                                    contentDescription = "All corridors clear radar illustration",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(16.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Text(
                                    text = if (responderState.laneOnlyMode) {
                                        "Your Lane Is Clear"
                                    } else {
                                        "All Corridors Clear"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "আপনার লেন দিয়ে কোনো জরুরি গাড়ি আসলে সাথে সাথে অটো কানেক্ট ও বাংলা ভয়েস অ্যালার্ট পাবেন।",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = BengaliFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(visibleCorridors, key = { it.corridor.id }) { matched ->
                        ActiveCorridorCard(
                            matched = matched,
                            isSelected = matched.corridor.id == selectedCorridor?.corridor?.id,
                            onSelect = { onSelectCorridor(matched.corridor.id) },
                            onSpeakAlert = { onSpeakAlert(matched.corridor.bengaliAlert) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveCorridorCard(
    matched: MatchedLaneCorridor,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onSpeakAlert: () -> Unit
) {
    val corridor = matched.corridor
    val isAmbulance = corridor.vehicleEnum() == VehicleType.AMBULANCE
    val badgeColor = if (isAmbulance) EmergencyCrimson else Color(0xFFEA580C)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (matched.isOnMyLane) {
                EmergencyCrimson.copy(alpha = 0.06f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            width = if (matched.isOnMyLane || isSelected) 2.dp else 1.dp,
            color = when {
                matched.isOnMyLane -> EmergencyCrimson
                isSelected -> CorridorEmerald
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        ),
        modifier = Modifier
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .testTag("corridor_card_${corridor.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Auto-Connected Lane Banner when route intersects this officer's lane!
            if (matched.isOnMyLane) {
                Surface(
                    color = EmergencyCrimson,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Hub,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ON YOUR LANE • AUTO-CONNECTED (${matched.distanceToLaneMeters}m)",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "আপনার লেনেই গাড়ি আসছে — এখনই রাস্তা ক্লিয়ার করুন!",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = BengaliFontFamily),
                                color = Color.White.copy(alpha = 0.94f)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isAmbulance) Icons.Filled.LocalHospital else Icons.Filled.LocalFireDepartment,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${corridor.vehicleEnum().bengaliLabel} • ${corridor.vehicleLabel}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = BengaliFontFamily),
                            color = badgeColor
                        )
                    }
                }

                Surface(
                    color = CorridorEmerald,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${corridor.etaMinutes} min ETA",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Route,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "${corridor.originName} → ${corridor.destinationName}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "Dest: %.1f km", corridor.distanceKm),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (matched.distanceFromOfficerKm > 0.0) {
                    Text(
                        text = String.format(Locale.US, "From post: %.1f km", matched.distanceFromOfficerKm),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmergencyCrimson,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (corridor.roadSummary.isNotBlank()) {
                    Text(
                        text = corridor.roadSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Gemini Bengali Alert Banner
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.NotificationsActive,
                        contentDescription = null,
                        tint = EmergencyCrimson,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = corridor.bengaliAlert,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = BengaliFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onSpeakAlert,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("speak_alert_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "বাংলা অ্যালার্ট শুনুন",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = BengaliFontFamily)
                    )
                }

                OutlinedButton(
                    onClick = onSelect,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Focus Map")
                }
            }
        }
    }
}

private fun triggerSubtlePulse(context: Context) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator?.vibrate(
                VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        } else {
            @Suppress("DEPRECATION")
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            @Suppress("DEPRECATION")
            vibrator?.vibrate(180L)
        }
    }
}
