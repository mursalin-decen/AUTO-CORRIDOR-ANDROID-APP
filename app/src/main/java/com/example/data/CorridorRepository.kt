package com.example.data

import android.content.Context
import com.example.R
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.model.CorridorStatus
import com.example.model.EmergencyCorridor
import com.example.model.LaneResponder
import com.example.model.OperatorProfile
import com.example.model.OperatorRole
import com.example.model.VehicleType
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val AUTO_EXPIRY_MILLIS = 3 * 60 * 1000L
private const val LANE_RESPONDER_EXPIRY_MILLIS = 30 * 60 * 1000L

class CorridorRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeOperatorProfile(userId: String): Flow<OperatorProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch" }
        val docRef = db.collection("users").document(userId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            OperatorProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertOperatorProfile(
        displayName: String,
        preferredRole: OperatorRole,
        vehicleLabel: String,
        vehicleType: VehicleType,
        radiusKm: Long,
        ttsEnabled: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanName = displayName.trim().take(60).ifBlank { "Operator" }
            val cleanVehicle = vehicleLabel.trim().take(40).ifBlank { "Amb-102" }
            val safeRadius = radiusKm.coerceIn(0L, 100L)

            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to cleanName,
                    "preferredRole" to preferredRole.name,
                    "vehicleLabel" to cleanVehicle,
                    "vehicleType" to vehicleType.name,
                    "radiusKm" to safeRadius,
                    "ttsEnabled" to ttsEnabled,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "preferredRole" to preferredRole.name,
                        "vehicleLabel" to cleanVehicle,
                        "vehicleType" to vehicleType.name,
                        "radiusKm" to safeRadius,
                        "ttsEnabled" to ttsEnabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeOnDutyLaneResponders(): Flow<List<LaneResponder>> = flow {
        val uid = requireUserId()
        val path = "lane_responders"
        emitAll(
            db.collection(path)
                .whereEqualTo("activeDuty", true)
                .snapshots()
                .map { snapshot ->
                    val nowMs = System.currentTimeMillis()
                    snapshot.toObjects(
                        LaneResponder::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { responder ->
                        val updatedMs = (responder.updatedAt ?: responder.createdAt)?.toDate()?.time
                        updatedMs == null || (nowMs - updatedMs) <= LANE_RESPONDER_EXPIRY_MILLIS
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertLaneResponderPost(
        officerName: String,
        postName: String,
        lat: Double,
        lng: Double,
        activeDuty: Boolean
    ): Result<Unit> {
        var docPath = "lane_responders/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanOfficer = officerName.trim().take(60).ifBlank { "Lane Officer" }
            val cleanPost = postName.trim().take(140).ifBlank { "Roadside Duty Post" }
            val safeLat = lat.coerceIn(-90.0, 90.0)
            val safeLng = lng.coerceIn(-180.0, 180.0)

            val docRef = db.collection("lane_responders").document(uid)
            docPath = docRef.path
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "officerName" to cleanOfficer,
                    "postName" to cleanPost,
                    "lat" to safeLat,
                    "lng" to safeLng,
                    "activeDuty" to activeDuty,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "officerName" to cleanOfficer,
                        "postName" to cleanPost,
                        "lat" to safeLat,
                        "lng" to safeLng,
                        "activeDuty" to activeDuty,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeActiveCorridors(): Flow<List<EmergencyCorridor>> = flow {
        val uid = requireUserId()
        val path = "corridors"
        emitAll(
            db.collection(path)
                .whereEqualTo("status", CorridorStatus.ACTIVE.name)
                .snapshots()
                .map { snapshot ->
                    val nowMs = System.currentTimeMillis()
                    snapshot.toObjects(
                        EmergencyCorridor::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { corridor ->
                        val updatedMs = (corridor.updatedAt ?: corridor.createdAt)?.toDate()?.time
                        updatedMs == null || (nowMs - updatedMs) <= AUTO_EXPIRY_MILLIS
                    }.sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeDriverCorridors(driverId: String): Flow<List<EmergencyCorridor>> = flow {
        val uid = requireUserId()
        check(uid == driverId) { "Signed-in user mismatch" }
        val path = "corridors"
        emitAll(
            db.collection(path)
                .whereEqualTo("driverId", driverId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        EmergencyCorridor::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun startCorridor(
        driverName: String,
        vehicleLabel: String,
        vehicleType: VehicleType,
        originName: String,
        destinationName: String,
        originLat: Double,
        originLng: Double,
        destLat: Double,
        destLng: Double,
        distanceKm: Double,
        etaMinutes: Int,
        bengaliAlert: String,
        roadSummary: String,
        routePolyline: String
    ): Result<String> {
        var docPath = "corridors"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("corridors").document()
            docPath = docRef.path

            val payload = mapOf(
                "driverId" to uid,
                "driverName" to driverName.trim().take(60).ifBlank { "Emergency Unit" },
                "vehicleLabel" to vehicleLabel.trim().take(40).ifBlank { "Amb-102" },
                "vehicleType" to vehicleType.name,
                "originName" to originName.trim().take(140).ifBlank { "Current Location" },
                "destinationName" to destinationName.trim().take(140).ifBlank { "Emergency Hospital" },
                "originLat" to originLat.coerceIn(-90.0, 90.0),
                "originLng" to originLng.coerceIn(-180.0, 180.0),
                "destLat" to destLat.coerceIn(-90.0, 90.0),
                "destLng" to destLng.coerceIn(-180.0, 180.0),
                "currentLat" to originLat.coerceIn(-90.0, 90.0),
                "currentLng" to originLng.coerceIn(-180.0, 180.0),
                "distanceKm" to distanceKm.coerceIn(0.0, 20000.0),
                "etaMinutes" to etaMinutes.coerceIn(0, 10000),
                "bengaliAlert" to bengaliAlert.trim().take(600).ifBlank { "জরুরি গাড়ি আসছে, অনুগ্রহ করে পথ ফাঁকা করুন।" },
                "roadSummary" to roadSummary.trim().take(200),
                "routePolyline" to routePolyline.take(12000),
                "status" to CorridorStatus.ACTIVE.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateCorridorTelemetry(
        corridorId: String,
        currentLat: Double,
        currentLng: Double,
        distanceKm: Double,
        etaMinutes: Int,
        bengaliAlert: String,
        roadSummary: String,
        routePolyline: String
    ): Result<Unit> {
        val docPath = "corridors/$corridorId"
        return try {
            requireUserId()
            require(corridorId.isNotBlank()) { "Corridor ID must not be blank" }
            db.document(docPath).update(
                mapOf(
                    "currentLat" to currentLat.coerceIn(-90.0, 90.0),
                    "currentLng" to currentLng.coerceIn(-180.0, 180.0),
                    "distanceKm" to distanceKm.coerceIn(0.0, 20000.0),
                    "etaMinutes" to etaMinutes.coerceIn(0, 10000),
                    "bengaliAlert" to bengaliAlert.trim().take(600).ifBlank { "জরুরি গাড়ি আসছে, পথ ফাঁকা করুন।" },
                    "roadSummary" to roadSummary.trim().take(200),
                    "routePolyline" to routePolyline.take(12000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun completeCorridor(corridorId: String, finalAlert: String): Result<Unit> {
        val docPath = "corridors/$corridorId"
        return try {
            requireUserId()
            require(corridorId.isNotBlank()) { "Corridor ID must not be blank" }
            db.document(docPath).update(
                mapOf(
                    "status" to CorridorStatus.COMPLETED.name,
                    "distanceKm" to 0.0,
                    "etaMinutes" to 0,
                    "bengaliAlert" to finalAlert.trim().take(600).ifBlank { "জরুরি করিডর ট্রিপ সম্পন্ন হয়েছে।" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }
}
