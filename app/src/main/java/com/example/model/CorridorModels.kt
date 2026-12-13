package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class OperatorRole(val label: String, val bengaliLabel: String) {
    DRIVER("Emergency Driver", "জরুরি গাড়ি চালক"),
    RESPONDER("Lane Traffic Control", "লেন ট্রাফিক কন্ট্রোল");

    companion object {
        fun fromRaw(raw: String?): OperatorRole =
            entries.firstOrNull { it.name == raw } ?: DRIVER
    }
}

enum class VehicleType(val label: String, val bengaliLabel: String) {
    AMBULANCE("Ambulance", "অ্যাম্বুলেন্স"),
    FIRE_SERVICE("Fire Service", "ফায়ার সার্ভিস");

    companion object {
        fun fromRaw(raw: String?): VehicleType =
            entries.firstOrNull { it.name == raw } ?: AMBULANCE
    }
}

enum class CorridorStatus {
    ACTIVE,
    COMPLETED;

    companion object {
        fun fromRaw(raw: String?): CorridorStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

data class GeoPointData(
    val lat: Double,
    val lng: Double
)

data class PlaceSuggestion(
    val name: String,
    val district: String,
    val category: String,
    val lat: Double,
    val lng: Double
)

data class RouteComputation(
    val distanceKm: Double,
    val etaMinutes: Int,
    val roadSummary: String,
    val points: List<GeoPointData>,
    val encodedPolyline: String,
    val isOsrmLive: Boolean
)

@Keep
@IgnoreExtraProperties
data class OperatorProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val preferredRole: String = OperatorRole.DRIVER.name,
    val vehicleLabel: String = "Amb-102",
    val vehicleType: String = VehicleType.AMBULANCE.name,
    val radiusKm: Long = 0L,
    val ttsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LaneResponder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val officerName: String = "",
    val postName: String = "",
    val lat: Double = 0.0,
    val lng: Double = 0.0,
    val activeDuty: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmergencyCorridor(
    @DocumentId val id: String = "",
    val driverId: String = "",
    val driverName: String = "",
    val vehicleLabel: String = "",
    val vehicleType: String = VehicleType.AMBULANCE.name,
    val originName: String = "",
    val destinationName: String = "",
    val originLat: Double = 0.0,
    val originLng: Double = 0.0,
    val destLat: Double = 0.0,
    val destLng: Double = 0.0,
    val currentLat: Double = 0.0,
    val currentLng: Double = 0.0,
    val distanceKm: Double = 0.0,
    val etaMinutes: Long = 0L,
    val bengaliAlert: String = "",
    val roadSummary: String = "",
    val routePolyline: String = "",
    val status: String = CorridorStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun vehicleEnum(): VehicleType = VehicleType.fromRaw(vehicleType)
    fun statusEnum(): CorridorStatus = CorridorStatus.fromRaw(status)
}

data class MatchedLaneOfficer(
    val responder: LaneResponder,
    val distanceToLaneMeters: Int,
    val distanceFromVehicleKm: Double
)

data class MatchedLaneCorridor(
    val corridor: EmergencyCorridor,
    val isOnMyLane: Boolean,
    val distanceToLaneMeters: Int,
    val distanceFromOfficerKm: Double
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
