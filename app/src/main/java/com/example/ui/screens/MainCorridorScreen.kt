package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.BengaliAiAlertService
import com.example.data.CorridorRepository
import com.example.data.RoutingAndGeocodingService
import com.example.firebase.signOut
import com.example.location.BengaliTtsManager
import com.example.location.LocationTracker
import com.example.model.OperatorRole
import com.example.model.UiState
import com.example.ui.theme.BengaliFontFamily
import com.example.ui.theme.EmergencyCrimsonBright
import com.example.viewmodel.CorridorViewModel
import com.google.firebase.firestore.FirebaseFirestore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainCorridorScreen(
    currentUserId: String,
    currentUserName: String,
    initialRole: OperatorRole? = null,
    onSignedOut: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val ttsManager = remember(context) { BengaliTtsManager(context) }
    DisposableEffect(ttsManager) {
        onDispose { ttsManager.shutdown() }
    }
    val ttsStatus by ttsManager.status.collectAsStateWithLifecycle()

    val viewModel: CorridorViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                CorridorViewModel(
                    repository = CorridorRepository(db),
                    routingService = RoutingAndGeocodingService(),
                    aiAlertService = BengaliAiAlertService(),
                    locationTracker = LocationTracker(app),
                    currentUserId = currentUserId,
                    currentUserName = currentUserName,
                    initialRole = initialRole
                )
            }
        }
    )

    val selectedRole by viewModel.selectedRole.collectAsStateWithLifecycle()
    val driverState by viewModel.driverState.collectAsStateWithLifecycle()
    val responderState by viewModel.responderState.collectAsStateWithLifecycle()
    val activeCorridorsState by viewModel.activeCorridors.collectAsStateWithLifecycle()
    val driverHistoryState by viewModel.driverCorridors.collectAsStateWithLifecycle()
    val onDutyLaneResponders by viewModel.onDutyLaneResponders.collectAsStateWithLifecycle()
    val matchedLaneOfficers by viewModel.matchedLaneOfficers.collectAsStateWithLifecycle()
    val matchedCorridorsForOfficer by viewModel.matchedCorridorsForOfficer.collectAsStateWithLifecycle()

    val activeCount = (activeCorridorsState as? UiState.Success)?.data?.size ?: 0
    val onMyLaneCount = (matchedCorridorsForOfficer as? UiState.Success)?.data?.count { it.isOnMyLane } ?: 0
    val badgeCount = if (onMyLaneCount > 0) onMyLaneCount else activeCount

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val fine = results[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarse = results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(fine || coarse)
    }

    LaunchedEffect(Unit) {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
            viewModel.onLocationPermissionResult(true)
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Auto-Corridor",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                if (activeCount > 0) {
                                    Surface(
                                        color = EmergencyCrimsonBright,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Text(
                                            text = if (onMyLaneCount > 0) "$onMyLaneCount ON LANE" else "$activeCount LIVE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "${selectedRole.label} • ${selectedRole.bengaliLabel}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = BengaliFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                onSignedOut()
                                signOut(credentialManager, scope)
                            },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Sign out"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        NavigationBarItem(
                            selected = selectedRole == OperatorRole.DRIVER,
                            onClick = { viewModel.switchRole(OperatorRole.DRIVER) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (matchedLaneOfficers.isNotEmpty()) {
                                            Badge { Text(matchedLaneOfficers.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (selectedRole == OperatorRole.DRIVER) {
                                            Icons.Filled.DirectionsCar
                                        } else {
                                            Icons.Outlined.DirectionsCar
                                        },
                                        contentDescription = "Driver Mode"
                                    )
                                }
                            },
                            label = { Text("Driver Mode") },
                            modifier = Modifier.testTag("nav_driver_tab")
                        )
                        NavigationBarItem(
                            selected = selectedRole == OperatorRole.RESPONDER,
                            onClick = { viewModel.switchRole(OperatorRole.RESPONDER) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (badgeCount > 0) {
                                            Badge { Text(badgeCount.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (selectedRole == OperatorRole.RESPONDER) {
                                            Icons.Filled.Radar
                                        } else {
                                            Icons.Outlined.Radar
                                        },
                                        contentDescription = "Lane Control"
                                    )
                                }
                            },
                            label = { Text("Lane Control") },
                            modifier = Modifier.testTag("nav_responder_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NavigationRailItem(
                            selected = selectedRole == OperatorRole.DRIVER,
                            onClick = { viewModel.switchRole(OperatorRole.DRIVER) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (matchedLaneOfficers.isNotEmpty()) {
                                            Badge { Text(matchedLaneOfficers.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (selectedRole == OperatorRole.DRIVER) {
                                            Icons.Filled.DirectionsCar
                                        } else {
                                            Icons.Outlined.DirectionsCar
                                        },
                                        contentDescription = "Driver Mode"
                                    )
                                }
                            },
                            label = { Text("Driver") },
                            modifier = Modifier.testTag("rail_driver_tab")
                        )
                        NavigationRailItem(
                            selected = selectedRole == OperatorRole.RESPONDER,
                            onClick = { viewModel.switchRole(OperatorRole.RESPONDER) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (badgeCount > 0) {
                                            Badge { Text(badgeCount.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (selectedRole == OperatorRole.RESPONDER) {
                                            Icons.Filled.Radar
                                        } else {
                                            Icons.Outlined.Radar
                                        },
                                        contentDescription = "Lane Control"
                                    )
                                }
                            },
                            label = { Text("Lane Control") },
                            modifier = Modifier.testTag("rail_responder_tab")
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (selectedRole) {
                        OperatorRole.DRIVER -> DriverScreen(
                            state = driverState,
                            driverHistory = driverHistoryState,
                            matchedLaneOfficers = matchedLaneOfficers,
                            onDutyLaneResponders = onDutyLaneResponders,
                            onRequestLocationPermission = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            onRefreshGps = { viewModel.refreshGpsLocation() },
                            onUseQuickBdOrigin = { viewModel.setQuickBangladeshOriginForTest(it) },
                            onSelectVehicleType = { viewModel.setVehicleType(it) },
                            onVehicleLabelChange = { viewModel.setVehicleLabel(it) },
                            onDestinationQueryChange = { viewModel.onDestinationQueryChange(it) },
                            onSelectDestination = { viewModel.selectDestination(it) },
                            onMapPinDestination = { lat, lng -> viewModel.selectMapPinDestination(lat, lng) },
                            onToggleSimulation = { viewModel.setSimulationMode(it) },
                            onStartCorridor = { viewModel.startEmergencyCorridor() },
                            onEndCorridor = { viewModel.endEmergencyCorridor() },
                            onDismissError = { viewModel.clearDriverError() }
                        )

                        OperatorRole.RESPONDER -> CorridorControlScreen(
                            matchedCorridorsState = matchedCorridorsForOfficer,
                            onDutyResponders = onDutyLaneResponders,
                            responderState = responderState,
                            ttsStatus = ttsStatus,
                            onToggleActiveDuty = { viewModel.toggleActiveDuty(it) },
                            onToggleLaneOnlyMode = { viewModel.toggleLaneOnlyMode(it) },
                            onRadiusChange = { viewModel.setResponderRadius(it) },
                            onSetDutyLanePost = { lat, lng, label -> viewModel.setDutyLanePostLocation(lat, lng, label) },
                            onToggleTts = { viewModel.toggleTtsEnabled(it) },
                            onSelectCorridor = { viewModel.selectCorridorForMap(it) },
                            onSpeakAlert = { ttsManager.speak(it) }
                        )
                    }
                }
            }
        }
    }
}
