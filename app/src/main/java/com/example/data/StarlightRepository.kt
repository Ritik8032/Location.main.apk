package com.example.data

import com.google.firebase.Firebase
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

class StarlightRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        check(!uid.isNullOrBlank()) {
            "Please sign in with Google before accessing cloud beacons."
        }
        return uid
    }

    /**
     * Fetches the user's permanent device code from Firestore (/users/{userId}/profile/beacon).
     * Creates it once using [localFallbackCode] if absent, and never overwrites it once locked.
     */
    suspend fun getOrCreatePermanentDeviceCode(
        userId: String,
        localFallbackCode: String,
        label: String
    ): Result<String> {
        val path = "users/$userId/profile/beacon"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed." }
            val profileRef = db.collection("users").document(userId)
                .collection("profile").document("beacon")
            val existing = profileRef.get().await()
            if (existing.exists()) {
                val lockedCode = existing.getString("deviceCode")
                if (!lockedCode.isNullOrBlank() && DeviceCodeUtils.isValidCode(lockedCode)) {
                    return Result.success(lockedCode)
                }
            }
            val safeCode = DeviceCodeUtils.normalizeCode(localFallbackCode)
                .takeIf { DeviceCodeUtils.isValidCode(it) }
                ?: DeviceCodeUtils.generateCode()
            val safeLabel = label.trim().ifBlank { "My Device" }.take(40)
            val payload = mapOf(
                "ownerId" to uid,
                "deviceCode" to safeCode,
                "label" to safeLabel,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            profileRef.set(payload).await()
            Result.success(safeCode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeDevice(code: String): Flow<DeviceBeacon?> = flow {
        val uid = requireUserId()
        val normalized = DeviceCodeUtils.normalizeCode(code)
        require(DeviceCodeUtils.isValidCode(normalized)) {
            "Device code must be 4–12 uppercase letters, numbers, or hyphens."
        }
        val path = "devices/$normalized"
        emitAll(
            db.collection("devices").document(normalized)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        null
                    } else {
                        snapshot.toObject(
                            DeviceBeacon::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertDeviceBeacon(
        code: String,
        label: String,
        fix: LocationFix,
        sharing: Boolean
    ): Result<Unit> {
        val normalized = DeviceCodeUtils.normalizeCode(code)
        val path = "devices/$normalized"
        return try {
            val uid = requireUserId()
            require(DeviceCodeUtils.isValidCode(normalized)) {
                "Invalid device code format."
            }
            val safeLabel = label.trim().ifBlank { "My Device" }.take(40)
            val safeLat = fix.lat.coerceIn(-90.0, 90.0)
            val safeLng = fix.lng.coerceIn(-180.0, 180.0)
            val safeAcc = fix.accuracyMeters.coerceIn(0.0, 100000.0)
            val safeSpeed = fix.speedMetersPerSec.coerceIn(0.0, 1000.0)
            val safeHeading = fix.headingDegrees.coerceIn(0.0, 360.0)

            val docRef = db.collection("devices").document(normalized)
            val existing = docRef.get().await()

            if (!existing.exists()) {
                val createPayload = mapOf(
                    "ownerId" to uid,
                    "code" to normalized,
                    "label" to safeLabel,
                    "lat" to safeLat,
                    "lng" to safeLng,
                    "accuracy" to safeAcc,
                    "speed" to safeSpeed,
                    "heading" to safeHeading,
                    "sharing" to sharing,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val existingOwner = existing.getString("ownerId")
                if (!existingOwner.isNullOrBlank() && existingOwner != uid) {
                    return Result.failure(
                        IllegalStateException("Code $normalized is already claimed. Tap regenerate for a fresh code.")
                    )
                }
                val updatePayload = mapOf(
                    "label" to safeLabel,
                    "lat" to safeLat,
                    "lng" to safeLng,
                    "accuracy" to safeAcc,
                    "speed" to safeSpeed,
                    "heading" to safeHeading,
                    "sharing" to sharing,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setSharingStatus(code: String, sharing: Boolean): Result<Unit> {
        val normalized = DeviceCodeUtils.normalizeCode(code)
        val path = "devices/$normalized"
        return try {
            val uid = requireUserId()
            require(DeviceCodeUtils.isValidCode(normalized)) { "Invalid device code." }
            val docRef = db.collection("devices").document(normalized)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                return Result.success(Unit)
            }
            val existingOwner = existing.getString("ownerId")
            if (existingOwner != uid) {
                return Result.success(Unit)
            }
            val updates = mapOf(
                "sharing" to sharing,
                "speed" to 0.0,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDeviceBeacon(code: String): Result<Unit> {
        val normalized = DeviceCodeUtils.normalizeCode(code)
        val path = "devices/$normalized"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("devices").document(normalized)
            val existing = docRef.get().await()
            if (existing.exists() && existing.getString("ownerId") == uid) {
                docRef.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeRecentCodes(userId: String): Flow<List<RecentCode>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed." }
        val path = "users/$userId/recentCodes"
        emitAll(
            db.collection("users").document(userId).collection("recentCodes")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        RecentCode::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastTrackedAt?.toDate()?.time ?: 0L }
                        .take(12)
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

    suspend fun saveRecentCode(userId: String, code: String, label: String = ""): Result<Unit> {
        val normalized = DeviceCodeUtils.normalizeCode(code)
        val path = "users/$userId/recentCodes/$normalized"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed." }
            require(DeviceCodeUtils.isValidCode(normalized)) { "Invalid code." }
            val safeLabel = label.trim().take(40)
            val docRef = db.collection("users").document(userId)
                .collection("recentCodes").document(normalized)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val createPayload = mapOf(
                    "code" to normalized,
                    "label" to safeLabel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastTrackedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createPayload).await()
            } else {
                val updatePayload = mapOf(
                    "label" to safeLabel.ifBlank { existing.getString("label").orEmpty() },
                    "lastTrackedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeRecentCode(userId: String, code: String): Result<Unit> {
        val normalized = DeviceCodeUtils.normalizeCode(code)
        val path = "users/$userId/recentCodes/$normalized"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed." }
            db.collection("users").document(userId)
                .collection("recentCodes").document(normalized)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
