package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SmartPrintableCloudRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    companion object {
        fun create(context: Context): SmartPrintableCloudRepository {
            val databaseId = context.getString(R.string.firestore_database_id)
            val firestore = FirebaseFirestore.getInstance(databaseId)
            return SmartPrintableCloudRepository(firestore, Firebase.auth)
        }
    }

    suspend fun ensureUserAccount(uid: String, email: String, displayName: String) {
        val path = "users/$uid"
        val docRef = db.collection("users").document(uid)
        val safeEmail = email.trim().take(160)
        val safeName = displayName.trim().ifBlank { safeEmail.substringBefore("@").ifBlank { "Student" } }.take(100)
        try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val data = mapOf(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "freeConversionsLeft" to DEFAULT_FREE_CONVERSIONS,
                    "totalConversions" to 0,
                    "premiumUntilMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(data).await()
            } else {
                val curEmail = snap.getString("email").orEmpty()
                val curName = snap.getString("displayName").orEmpty()
                if (curEmail != safeEmail || curName != safeName) {
                    docRef.update(
                        mapOf(
                            "email" to safeEmail,
                            "displayName" to safeName,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
        }
    }

    fun observeUserAccount(uid: String): Flow<UserAccount?> {
        val path = "users/$uid"
        return db.collection("users")
            .document(uid)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                if (cause is Exception) {
                    handleFirestoreError(cause, OperationType.GET, path, auth)
                }
                throw cause
            }
    }

    fun observeDeviceQuota(deviceHash: String): Flow<DeviceQuotaRecord?> {
        val path = "devices/$deviceHash"
        return db.collection("devices")
            .document(deviceHash)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(DeviceQuotaRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                if (cause is Exception) {
                    handleFirestoreError(cause, OperationType.GET, path, auth)
                }
                throw cause
            }
    }

    fun observePricingConfig(): Flow<AppPricingConfig> {
        val path = "appConfig/pricing"
        return db.collection("appConfig")
            .document("pricing")
            .snapshots()
            .map { snap ->
                val raw = if (!snap.exists()) {
                    AppPricingConfig()
                } else {
                    snap.toObject(AppPricingConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: AppPricingConfig()
                }
                raw.normalized()
            }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                if (cause is Exception) {
                    handleFirestoreError(cause, OperationType.GET, path, auth)
                }
                throw cause
            }
    }

    fun observeUserPayments(uid: String): Flow<List<PaymentRequest>> {
        val path = "paymentRequests"
        return db.collection("paymentRequests")
            .whereEqualTo("userId", uid)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(PaymentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                if (cause is Exception) {
                    handleFirestoreError(cause, OperationType.LIST, path, auth)
                }
                throw cause
            }
    }

    fun observeAllPaymentRequests(): Flow<List<PaymentRequest>> {
        val path = "paymentRequests"
        return db.collection("paymentRequests")
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(PaymentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                if (cause is Exception) {
                    handleFirestoreError(cause, OperationType.LIST, path, auth)
                }
                throw cause
            }
    }

    fun observeAllUsers(): Flow<List<UserAccount>> {
        val path = "users"
        return db.collection("users")
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            }
            .catch { cause ->
                if (cause is CancellationException) throw cause
                if (cause is Exception) {
                    handleFirestoreError(cause, OperationType.LIST, path, auth)
                }
                throw cause
            }
    }

    /**
     * Server-enforced Account + Device conversion gate.
     * - If active Premium: increments user's totalConversions only (never blocked by device free limit).
     * - Else: atomically verifies BOTH account freeConversionsLeft > 0 AND device freeConversionsUsed < 2,
     *   then decrements account quota and increments device quota together in one transaction.
     * - Prevents users from logging into multiple Gmail accounts on the same phone to farm free trials.
     */
    suspend fun consumeConversionCredit(uid: String, deviceHash: String) {
        val path = "users/$uid"
        val userRef = db.collection("users").document(uid)
        val deviceRef = db.collection("devices").document(deviceHash)
        try {
            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val deviceSnap = tx.get(deviceRef)
                if (!userSnap.exists()) {
                    throw QuotaExceededException("Account not initialized. Please check internet connection and retry.")
                }
                val freeLeft = (userSnap.getLong("freeConversionsLeft") ?: 0L).toInt()
                val total = (userSnap.getLong("totalConversions") ?: 0L).toInt()
                val premiumUntilMs = userSnap.getLong("premiumUntilMs") ?: 0L
                val now = System.currentTimeMillis()

                if (premiumUntilMs > now) {
                    tx.update(
                        userRef,
                        mapOf(
                            "totalConversions" to (total + 1),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    return@runTransaction
                }

                val deviceUsed = if (deviceSnap.exists()) {
                    (deviceSnap.getLong("freeConversionsUsed") ?: 0L).toInt()
                } else {
                    0
                }

                if (deviceUsed >= DEFAULT_FREE_CONVERSIONS) {
                    throw QuotaExceededException(
                        "Free conversions have already been used on this device. Upgrade to Premium to continue."
                    )
                }

                if (freeLeft <= 0) {
                    throw QuotaExceededException()
                }

                tx.update(
                    userRef,
                    mapOf(
                        "freeConversionsLeft" to (freeLeft - 1),
                        "totalConversions" to (total + 1),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                if (!deviceSnap.exists()) {
                    tx.set(
                        deviceRef,
                        mapOf(
                            "deviceHash" to deviceHash,
                            "freeConversionsUsed" to 1,
                            "firstUid" to uid,
                            "lastUid" to uid,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.update(
                        deviceRef,
                        mapOf(
                            "freeConversionsUsed" to (deviceUsed + 1),
                            "lastUid" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
        } catch (e: QuotaExceededException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
        }
    }

    /**
     * Screenshot-only UPI payment proof submission.
     */
    suspend fun submitPaymentScreenshot(
        uid: String,
        email: String,
        displayName: String,
        amountInr: Int,
        durationDays: Int,
        proofImageBase64: String
    ) {
        require(proofImageBase64.length in 100..260_000) {
            "Screenshot image is invalid or too large. Please pick a clear screenshot."
        }
        val docRef = db.collection("paymentRequests").document()
        val path = "paymentRequests/${docRef.id}"
        val payload = mapOf(
            "userId" to uid,
            "userEmail" to email.trim().take(160),
            "userName" to displayName.trim().ifBlank { "Student" }.take(100),
            "amountInr" to amountInr.coerceIn(1, 10000),
            "durationDays" to durationDays.coerceIn(1, 365),
            "proofImageBase64" to proofImageBase64,
            "status" to "pending",
            "rejectionReason" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path, auth)
        }
    }

    suspend fun adminApprovePayment(request: PaymentRequest) {
        val reqRef = db.collection("paymentRequests").document(request.id)
        val userRef = db.collection("users").document(request.userId)
        try {
            db.runTransaction { tx ->
                val reqSnap = tx.get(reqRef)
                val userSnap = tx.get(userRef)
                if (!reqSnap.exists()) error("Payment request not found")
                if (reqSnap.getString("status") == "approved") return@runTransaction

                val currentPremiumUntil = userSnap.getLong("premiumUntilMs") ?: 0L
                val now = System.currentTimeMillis()
                val baseMs = maxOf(now, currentPremiumUntil)
                val newPremiumUntil = baseMs + request.durationDays.toLong() * 86_400_000L

                tx.update(
                    reqRef,
                    mapOf(
                        "status" to "approved",
                        "rejectionReason" to "",
                        "decidedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (userSnap.exists()) {
                    tx.update(
                        userRef,
                        mapOf(
                            "premiumUntilMs" to newPremiumUntil,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "paymentRequests/${request.id}", auth)
        }
    }

    suspend fun adminRejectPayment(requestId: String, reason: String) {
        val path = "paymentRequests/$requestId"
        val cleanReason = reason.trim()
            .ifBlank { "Payment could not be verified. Please upload a clear UPI screenshot showing UTR / Transaction ID." }
            .take(200)
        try {
            db.collection("paymentRequests")
                .document(requestId)
                .update(
                    mapOf(
                        "status" to "rejected",
                        "rejectionReason" to cleanReason,
                        "decidedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
        }
    }

    suspend fun adminUpdatePricingConfig(config: AppPricingConfig) {
        val path = "appConfig/pricing"
        try {
            db.collection("appConfig")
                .document("pricing")
                .set(config.toFirestoreMap())
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
        }
    }
}
