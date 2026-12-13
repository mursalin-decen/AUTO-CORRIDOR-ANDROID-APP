package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BangladeshDestinations
import com.example.data.BengaliAiAlertService
import com.example.data.CorridorRepository
import com.example.data.RoutingAndGeocodingService
import com.example.location.LocationTracker
import com.example.model.EmergencyCorridor
import com.example.model.GeoPointData
import com.example.model.LaneResponder
import com.example.model.MatchedLaneCorridor
import com.example.model.MatchedLaneOfficer
import com.example.model.OperatorProfile
import com.example.model.OperatorRole
import com.example.model.PlaceSuggestion
import com.example.model.RouteComputation
import com.example.model.UiState
import com.example.model.VehicleType
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private const val VM_TAG = "CorridorVM"
private const val STOP_TIMEOUT_MS = 5000L
private const val TELEMETRY_INTERVAL_MS = 5000L

data class DriverUiState(
    val vehicleType: VehicleType = VehicleType.AMBULANCE,
    val vehicleLabel: String = "Amb-102",
    val originPoint: GeoPointData? = null,
    val originName: String = "Detecting GPS location...",
    val hasLocationPermission: Boolean = false,
    val isResolvingOrigin: Boolean = false,
    val destinationQuery: String = "",
    val suggestions: List<PlaceSuggestion> = BangladeshDestinations.cachedPlaces.take(6),
    val isSearchingPlaces: Boolean = false,
    val selectedDestination: PlaceSuggestion? = null,
    val routePreview: RouteComputation? = null,
    val isComputingRoute: Boolean = false,
    val activeCorridorId: String? = null,
    val isStartingTrip: Boolean = false,
    val isSimulatingRoute: Boolean = false,
    val simulationStepIndex: Int = 0,
    val latestBengaliAlert: String = "",
    val latestJunctionAdvice: String = "",
    val aiErrorMessage: String? = null,
    val lastSyncTimestampMs: Long? = null,
    val syncCount: Int = 0,
    val errorMessage: String? = null
)

data class ResponderUiState(
    val responderLocation: GeoPointData? = null,
    val postName: String = "Detecting lane position...",
    val activeDuty: Boolean = true,
    val laneOnlyMode: Boolean = false,
    val radiusFilterKm: Long = 0L, // 0 = All BD / Auto Lane
    val ttsEnabled: Boolean = true,
    val selectedCorridorId: String? = null,
    val dutyStatusMessage: String? = null
)

class CorridorViewModel(
    private val repository: CorridorRepository,
    private val routingService: RoutingAndGeocodingService,
    private val aiAlertService: BengaliAiAlertService,
    private val locationTracker: LocationTracker,
    private val currentUserId: String,
    private val currentUserName: String,
    initialRole: OperatorRole? = null
) : ViewModel() {

    private val _selectedRole = MutableStateFlow(initialRole ?: OperatorRole.DRIVER)
    val selectedRole: StateFlow<OperatorRole> = _selectedRole.asStateFlow()

    private val _driverState = MutableStateFlow(DriverUiState())
    val driverState: StateFlow<DriverUiState> = _driverState.asStateFlow()

    private val _responderState = MutableStateFlow(ResponderUiState())
    val responderState: StateFlow<ResponderUiState> = _responderState.asStateFlow()

    val operatorProfile: StateFlow<OperatorProfile?> = repository.observeOperatorProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(VM_TAG, "Error observing operator profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = null
        )

    val onDutyLaneResponders: StateFlow<List<LaneResponder>> = repository.observeOnDutyLaneResponders()
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(VM_TAG, "Error observing lane responders", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val activeCorridors: StateFlow<UiState<List<EmergencyCorridor>>> = repository.observeActiveCorridors()
        .map<List<EmergencyCorridor>, UiState<List<EmergencyCorridor>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(VM_TAG, "Error observing active corridors", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load active corridors"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val driverCorridors: StateFlow<UiState<List<EmergencyCorridor>>> = repository.observeDriverCorridors(currentUserId)
        .map<List<EmergencyCorridor>, UiState<List<EmergencyCorridor>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(VM_TAG, "Error observing driver corridors", rootError)
            emit(UiState.Error(rootError.message ?: "Failed to load trip history"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    /**
     * Automatically matches on-duty roadside Lane Officers whose post falls within 650m
     * of the driver's current OSRM route polyline.
     */
    val matchedLaneOfficers: StateFlow<List<MatchedLaneOfficer>> = combine(
        _driverState,
        onDutyLaneResponders
    ) { driver, responders ->
        val routePoints = driver.routePreview?.points.orEmpty().ifEmpty {
            val origin = driver.originPoint
            val dest = driver.selectedDestination
            if (origin != null && dest != null) {
                listOf(origin, GeoPointData(dest.lat, dest.lng))
            } else {
                emptyList()
            }
        }
        if (routePoints.isEmpty()) return@combine emptyList()
        val vehiclePos = driver.originPoint

        responders.mapNotNull { officer ->
            val distToLaneKm = BangladeshDestinations.distanceToRouteKm(
                officer.lat,
                officer.lng,
                routePoints
            )
            if (distToLaneKm <= BangladeshDestinations.LANE_MATCH_THRESHOLD_KM) {
                val distFromVehicleKm = if (vehiclePos != null) {
                    BangladeshDestinations.haversineKm(
                        vehiclePos.lat,
                        vehiclePos.lng,
                        officer.lat,
                        officer.lng
                    )
                } else {
                    0.0
                }
                MatchedLaneOfficer(
                    responder = officer,
                    distanceToLaneMeters = (distToLaneKm * 1000.0).roundToInt(),
                    distanceFromVehicleKm = (distFromVehicleKm * 10.0).roundToInt() / 10.0
                )
            } else {
                null
            }
        }.sortedBy { it.distanceFromVehicleKm }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    /**
     * Automatically flags active emergency corridors whose OSRM route passes through
     * the logged-in Traffic Lane Officer's duty lane (<= 650m of route centerline).
     */
    val matchedCorridorsForOfficer: StateFlow<UiState<List<MatchedLaneCorridor>>> = combine(
        activeCorridors,
        _responderState
    ) { corridorsState, responder ->
        when (corridorsState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> corridorsState
            is UiState.Success -> {
                val officerLoc = responder.responderLocation
                val enriched = corridorsState.data.map { corridor ->
                    if (officerLoc == null) {
                        MatchedLaneCorridor(
                            corridor = corridor,
                            isOnMyLane = false,
                            distanceToLaneMeters = Int.MAX_VALUE,
                            distanceFromOfficerKm = 0.0
                        )
                    } else {
                        val routePts = BangladeshDestinations.decodeCompactPolyline(corridor.routePolyline)
                            .ifEmpty {
                                listOf(
                                    GeoPointData(corridor.currentLat, corridor.currentLng),
                                    GeoPointData(corridor.destLat, corridor.destLng)
                                )
                            }
                        val distToLaneKm = BangladeshDestinations.distanceToRouteKm(
                            officerLoc.lat,
                            officerLoc.lng,
                            routePts
                        )
                        val distFromOfficerKm = BangladeshDestinations.haversineKm(
                            officerLoc.lat,
                            officerLoc.lng,
                            corridor.currentLat,
                            corridor.currentLng
                        )
                        val onLane = distToLaneKm <= BangladeshDestinations.LANE_MATCH_THRESHOLD_KM
                        MatchedLaneCorridor(
                            corridor = corridor,
                            isOnMyLane = onLane,
                            distanceToLaneMeters = (distToLaneKm * 1000.0).roundToInt(),
                            distanceFromOfficerKm = (distFromOfficerKm * 10.0).roundToInt() / 10.0
                        )
                    }
                }.filter { item ->
                    when {
                        responder.laneOnlyMode -> item.isOnMyLane
                        responder.radiusFilterKm > 0L && officerLoc != null ->
                            item.isOnMyLane || item.distanceFromOfficerKm <= responder.radiusFilterKm.toDouble()
                        else -> true
                    }
                }.sortedWith(
                    compareByDescending<MatchedLaneCorridor> { it.isOnMyLane }
                        .thenBy { it.distanceFromOfficerKm }
                )
                UiState.Success(enriched)
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = UiState.Loading
    )

    private var searchJob: Job? = null
    private var telemetryJob: Job? = null
    private var gpsObserverJob: Job? = null
    private var profileAppliedOnce = false

    init {
        if (initialRole != null) {
            persistProfilePreferences()
        }
        viewModelScope.launch {
            operatorProfile.collect { profile ->
                if (profile != null && !profileAppliedOnce) {
                    profileAppliedOnce = true
                    if (initialRole == null) {
                        _selectedRole.value = OperatorRole.fromRaw(profile.preferredRole)
                    }
                    _driverState.update {
                        it.copy(
                            vehicleType = VehicleType.fromRaw(profile.vehicleType),
                            vehicleLabel = profile.vehicleLabel.ifBlank { "Amb-102" }
                        )
                    }
                    _responderState.update {
                        it.copy(
                            radiusFilterKm = profile.radiusKm,
                            ttsEnabled = profile.ttsEnabled
                        )
                    }
                }
            }
        }
    }

    fun switchRole(role: OperatorRole) {
        _selectedRole.value = role
        persistProfilePreferences()
        if (role == OperatorRole.RESPONDER && _responderState.value.activeDuty) {
            syncLaneResponderPresence()
        }
    }

    fun setVehicleType(type: VehicleType) {
        val defaultLabel = if (type == VehicleType.AMBULANCE) "Amb-102" else "Fire-07"
        _driverState.update { state ->
            val updatedLabel = if (state.vehicleLabel == "Amb-102" || state.vehicleLabel == "Fire-07" || state.vehicleLabel.isBlank()) {
                defaultLabel
            } else {
                state.vehicleLabel
            }
            state.copy(vehicleType = type, vehicleLabel = updatedLabel)
        }
        persistProfilePreferences()
    }

    fun setVehicleLabel(label: String) {
        _driverState.update { it.copy(vehicleLabel = label.take(40)) }
    }

    fun setResponderRadius(radiusKm: Long) {
        _responderState.update { it.copy(radiusFilterKm = radiusKm, laneOnlyMode = false) }
        persistProfilePreferences()
    }

    fun toggleLaneOnlyMode(laneOnly: Boolean) {
        _responderState.update { it.copy(laneOnlyMode = laneOnly) }
    }

    fun toggleActiveDuty(activeDuty: Boolean) {
        _responderState.update { it.copy(activeDuty = activeDuty) }
        syncLaneResponderPresence()
    }

    fun setDutyLanePostLocation(lat: Double, lng: Double, customPostLabel: String? = null) {
        viewModelScope.launch {
            val resolvedName = customPostLabel ?: routingService.reverseGeocode(lat, lng)
            _responderState.update {
                it.copy(
                    responderLocation = GeoPointData(lat, lng),
                    postName = resolvedName,
                    activeDuty = true,
                    dutyStatusMessage = "Duty lane set to $resolvedName"
                )
            }
            syncLaneResponderPresence()
        }
    }

    fun toggleTtsEnabled(enabled: Boolean) {
        _responderState.update { it.copy(ttsEnabled = enabled) }
        persistProfilePreferences()
    }

    fun selectCorridorForMap(corridorId: String?) {
        _responderState.update { it.copy(selectedCorridorId = corridorId) }
    }

    fun clearDriverError() {
        _driverState.update { it.copy(errorMessage = null, aiErrorMessage = null) }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _driverState.update { it.copy(hasLocationPermission = granted) }
        if (granted) {
            refreshGpsLocation()
            startPassiveGpsObserver()
        }
    }

    fun refreshGpsLocation() {
        viewModelScope.launch {
            _driverState.update { it.copy(isResolvingOrigin = true, errorMessage = null) }
            val point = locationTracker.fetchCurrentLocation()
            if (point != null) {
                applyDetectedOrigin(point)
            } else {
                _driverState.update {
                    it.copy(
                        isResolvingOrigin = false,
                        originName = "GPS signal unavailable — enable Location Services"
                    )
                }
            }
        }
    }

    private fun startPassiveGpsObserver() {
        if (gpsObserverJob?.isActive == true) return
        gpsObserverJob = viewModelScope.launch {
            locationTracker.observeLocationUpdates(10_000L)
                .catch { e ->
                    if (e is CancellationException) throw e
                    Log.w(VM_TAG, "Passive GPS update failed: ${e.message}")
                }
                .collect { point ->
                    if (_responderState.value.responderLocation == null) {
                        val areaName = routingService.reverseGeocode(point.lat, point.lng)
                        _responderState.update {
                            it.copy(responderLocation = point, postName = areaName)
                        }
                        if (_selectedRole.value == OperatorRole.RESPONDER && _responderState.value.activeDuty) {
                            syncLaneResponderPresence()
                        }
                    }
                    val currentDriver = _driverState.value
                    if (currentDriver.originPoint == null) {
                        applyDetectedOrigin(point)
                    } else if (currentDriver.activeCorridorId == null) {
                        _driverState.update { it.copy(originPoint = point) }
                    }
                }
        }
    }

    private suspend fun applyDetectedOrigin(point: GeoPointData) {
        val areaName = routingService.reverseGeocode(point.lat, point.lng)
        if (_responderState.value.responderLocation == null) {
            _responderState.update {
                it.copy(responderLocation = point, postName = areaName)
            }
            if (_selectedRole.value == OperatorRole.RESPONDER && _responderState.value.activeDuty) {
                syncLaneResponderPresence()
            }
        }
        _driverState.update {
            it.copy(
                originPoint = point,
                originName = areaName,
                isResolvingOrigin = false
            )
        }
        val dest = _driverState.value.selectedDestination
        if (dest != null && _driverState.value.activeCorridorId == null) {
            computePreviewRoute(point, dest)
        }
    }

    fun setQuickBangladeshOriginForTest(place: PlaceSuggestion) {
        val point = GeoPointData(place.lat, place.lng)
        _driverState.update {
            it.copy(
                originPoint = point,
                originName = place.name,
                isResolvingOrigin = false
            )
        }
        val dest = _driverState.value.selectedDestination
        if (dest != null && _driverState.value.activeCorridorId == null) {
            computePreviewRoute(point, dest)
        }
    }

    fun onDestinationQueryChange(query: String) {
        _driverState.update { it.copy(destinationQuery = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _driverState.update { it.copy(isSearchingPlaces = true) }
            delay(280L)
            val results = routingService.searchBangladeshPlaces(query)
            _driverState.update {
                it.copy(
                    suggestions = results,
                    isSearchingPlaces = false
                )
            }
        }
    }

    fun selectDestination(place: PlaceSuggestion) {
        _driverState.update {
            it.copy(
                selectedDestination = place,
                destinationQuery = place.name,
                errorMessage = null
            )
        }
        val origin = _driverState.value.originPoint
        if (origin != null) {
            computePreviewRoute(origin, place)
        }
    }

    fun selectMapPinDestination(lat: Double, lng: Double) {
        viewModelScope.launch {
            val label = routingService.reverseGeocode(lat, lng)
            val pinned = PlaceSuggestion(
                name = label,
                district = "Pinned on Map",
                category = "Pin",
                lat = lat,
                lng = lng
            )
            selectDestination(pinned)
        }
    }

    private fun computePreviewRoute(origin: GeoPointData, dest: PlaceSuggestion) {
        viewModelScope.launch {
            _driverState.update { it.copy(isComputingRoute = true) }
            val route = routingService.computeRoute(origin.lat, origin.lng, dest.lat, dest.lng)
            _driverState.update {
                it.copy(
                    routePreview = route,
                    isComputingRoute = false
                )
            }
        }
    }

    fun setSimulationMode(enabled: Boolean) {
        _driverState.update { it.copy(isSimulatingRoute = enabled) }
    }

    fun startEmergencyCorridor() {
        val state = _driverState.value
        val origin = state.originPoint
        val destination = state.selectedDestination

        if (origin == null) {
            _driverState.update { it.copy(errorMessage = "Waiting for GPS location. Please enable GPS first.") }
            return
        }
        if (destination == null) {
            _driverState.update { it.copy(errorMessage = "Please select or pin a destination first.") }
            return
        }
        if (state.isStartingTrip || state.activeCorridorId != null) return

        viewModelScope.launch {
            _driverState.update {
                it.copy(
                    isStartingTrip = true,
                    errorMessage = null,
                    aiErrorMessage = null
                )
            }

            val route = state.routePreview
                ?: routingService.computeRoute(origin.lat, origin.lng, destination.lat, destination.lng)

            val aiResult = aiAlertService.generateUrgentBengaliAlert(
                vehicleType = state.vehicleType,
                vehicleLabel = state.vehicleLabel.ifBlank { "Amb-102" },
                originName = state.originName,
                destinationName = destination.name,
                roadSummary = route.roadSummary,
                distanceKm = route.distanceKm,
                etaMinutes = route.etaMinutes
            )

            val bengaliAlertText: String
            val junctionAdvice: String
            val aiError: String?

            if (aiResult.isSuccess) {
                val generated = aiResult.getOrThrow()
                bengaliAlertText = generated.bengaliAlert
                junctionAdvice = generated.junctionAdvice
                aiError = null
            } else {
                val err = aiResult.exceptionOrNull()
                aiError = err?.localizedMessage ?: "Gemini AI alert generation failed"
                bengaliAlertText = "${state.vehicleType.bengaliLabel} (${state.vehicleLabel}) ${destination.name} অভিমুখে ${route.distanceKm} কিমি দূরে, সময় ${route.etaMinutes} মিনিট।"
                junctionAdvice = "সামনের লেন ফাঁকা করুন।"
            }

            val startResult = repository.startCorridor(
                driverName = currentUserName.ifBlank { "Emergency Unit" },
                vehicleLabel = state.vehicleLabel.ifBlank { "Amb-102" },
                vehicleType = state.vehicleType,
                originName = state.originName,
                destinationName = destination.name,
                originLat = origin.lat,
                originLng = origin.lng,
                destLat = destination.lat,
                destLng = destination.lng,
                distanceKm = route.distanceKm,
                etaMinutes = route.etaMinutes,
                bengaliAlert = bengaliAlertText,
                roadSummary = route.roadSummary,
                routePolyline = route.encodedPolyline
            )

            if (startResult.isSuccess) {
                val corridorId = startResult.getOrThrow()
                _driverState.update {
                    it.copy(
                        isStartingTrip = false,
                        activeCorridorId = corridorId,
                        routePreview = route,
                        simulationStepIndex = 0,
                        latestBengaliAlert = bengaliAlertText,
                        latestJunctionAdvice = junctionAdvice,
                        aiErrorMessage = aiError,
                        lastSyncTimestampMs = System.currentTimeMillis(),
                        syncCount = 1
                    )
                }
                persistProfilePreferences()
                startTelemetryLoop(corridorId, destination, route)
            } else {
                _driverState.update {
                    it.copy(
                        isStartingTrip = false,
                        aiErrorMessage = aiError,
                        errorMessage = startResult.exceptionOrNull()?.localizedMessage
                            ?: "Failed to start emergency corridor."
                    )
                }
            }
        }
    }

    private fun startTelemetryLoop(
        corridorId: String,
        destination: PlaceSuggestion,
        initialRoute: RouteComputation
    ) {
        telemetryJob?.cancel()
        telemetryJob = viewModelScope.launch {
            var currentRoute = initialRoute
            var tick = 0
            while (isActive) {
                delay(TELEMETRY_INTERVAL_MS)
                val state = _driverState.value
                if (state.activeCorridorId != corridorId) break
                tick++

                val nextPosition: GeoPointData = if (state.isSimulatingRoute && currentRoute.points.size > 1) {
                    val stepJump = max(1, currentRoute.points.size / 14)
                    val nextIdx = (state.simulationStepIndex + stepJump).coerceAtMost(currentRoute.points.lastIndex)
                    _driverState.update { it.copy(simulationStepIndex = nextIdx) }
                    currentRoute.points[nextIdx]
                } else {
                    locationTracker.fetchCurrentLocation() ?: state.originPoint ?: break
                }

                val updatedRoute = routingService.computeRoute(
                    fromLat = nextPosition.lat,
                    fromLng = nextPosition.lng,
                    toLat = destination.lat,
                    toLng = destination.lng
                )
                currentRoute = updatedRoute

                var alertText = state.latestBengaliAlert
                var adviceText = state.latestJunctionAdvice
                var aiError = state.aiErrorMessage

                if (tick % 4 == 0) {
                    val area = routingService.reverseGeocode(nextPosition.lat, nextPosition.lng)
                    val aiResult = aiAlertService.generateUrgentBengaliAlert(
                        vehicleType = state.vehicleType,
                        vehicleLabel = state.vehicleLabel.ifBlank { "Amb-102" },
                        originName = area,
                        destinationName = destination.name,
                        roadSummary = updatedRoute.roadSummary,
                        distanceKm = updatedRoute.distanceKm,
                        etaMinutes = updatedRoute.etaMinutes
                    )
                    if (aiResult.isSuccess) {
                        val generated = aiResult.getOrThrow()
                        alertText = generated.bengaliAlert
                        adviceText = generated.junctionAdvice
                        aiError = null
                    } else {
                        aiError = aiResult.exceptionOrNull()?.localizedMessage
                    }
                }

                val updateRes = repository.updateCorridorTelemetry(
                    corridorId = corridorId,
                    currentLat = nextPosition.lat,
                    currentLng = nextPosition.lng,
                    distanceKm = updatedRoute.distanceKm,
                    etaMinutes = updatedRoute.etaMinutes,
                    bengaliAlert = alertText,
                    roadSummary = updatedRoute.roadSummary,
                    routePolyline = updatedRoute.encodedPolyline
                )

                _driverState.update {
                    it.copy(
                        originPoint = nextPosition,
                        routePreview = updatedRoute,
                        latestBengaliAlert = alertText,
                        latestJunctionAdvice = adviceText,
                        aiErrorMessage = aiError,
                        lastSyncTimestampMs = System.currentTimeMillis(),
                        syncCount = it.syncCount + 1,
                        errorMessage = updateRes.exceptionOrNull()?.localizedMessage
                    )
                }

                val directMeters = BangladeshDestinations.haversineKm(
                    nextPosition.lat,
                    nextPosition.lng,
                    destination.lat,
                    destination.lng
                ) * 1000.0
                if (directMeters < 100.0 && state.isSimulatingRoute) {
                    endEmergencyCorridor()
                    break
                }
            }
        }
    }

    fun endEmergencyCorridor() {
        val corridorId = _driverState.value.activeCorridorId ?: return
        telemetryJob?.cancel()
        telemetryJob = null

        viewModelScope.launch {
            val res = repository.completeCorridor(
                corridorId = corridorId,
                finalAlert = "জরুরি করিডর ট্রিপ সম্পন্ন হয়েছে। সড়ক স্বাভাবিক।"
            )
            _driverState.update {
                it.copy(
                    activeCorridorId = null,
                    isSimulatingRoute = false,
                    simulationStepIndex = 0,
                    errorMessage = res.exceptionOrNull()?.localizedMessage
                )
            }
        }
    }

    private fun syncLaneResponderPresence() {
        val responder = _responderState.value
        val loc = responder.responderLocation ?: return
        viewModelScope.launch {
            repository.upsertLaneResponderPost(
                officerName = currentUserName.ifBlank { "Lane Officer" },
                postName = responder.postName,
                lat = loc.lat,
                lng = loc.lng,
                activeDuty = responder.activeDuty
            )
        }
    }

    private fun persistProfilePreferences() {
        viewModelScope.launch {
            val driver = _driverState.value
            val responder = _responderState.value
            repository.upsertOperatorProfile(
                displayName = currentUserName.ifBlank { "Operator" },
                preferredRole = _selectedRole.value,
                vehicleLabel = driver.vehicleLabel,
                vehicleType = driver.vehicleType,
                radiusKm = responder.radiusFilterKm,
                ttsEnabled = responder.ttsEnabled
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        telemetryJob?.cancel()
        gpsObserverJob?.cancel()
        searchJob?.cancel()
    }
}
