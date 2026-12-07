package com.example.firebase

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val ADMIN_EMAIL = "smartprintableofficial@gmail.com"
const val SUPPORT_EMAIL = "smartprintableofficial@gmail.com"
const val DEFAULT_FREE_CONVERSIONS = 2

/**
 * Computes effective free conversions remaining across BOTH the signed-in Google account
 * and the physical Android device (blocking multi-Gmail free-trial farming).
 * Note: Active Premium users always bypass this free quota check completely.
 */
fun computeEffectiveFreeConversionsLeft(
    accountFreeLeft: Int,
    deviceFreeUsed: Int
): Int {
    val deviceLeft = (DEFAULT_FREE_CONVERSIONS - deviceFreeUsed).coerceAtLeast(0)
    return minOf(accountFreeLeft.coerceAtLeast(0), deviceLeft)
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val freeConversionsLeft: Int = DEFAULT_FREE_CONVERSIONS,
    val totalConversions: Int = 0,
    val premiumUntilMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val hasActivePremium: Boolean
        get() = premiumUntilMs > System.currentTimeMillis()

    @get:Exclude
    val hasConversionAccess: Boolean
        get() = hasActivePremium || freeConversionsLeft > 0

    @get:Exclude
    val remainingPremiumDays: Int
        get() {
            val diff = premiumUntilMs - System.currentTimeMillis()
            if (diff <= 0L) return 0
            return ((diff + 86_399_999L) / 86_400_000L).toInt().coerceAtLeast(1)
        }
}

@Keep
@IgnoreExtraProperties
data class DeviceQuotaRecord(
    @DocumentId val id: String = "",
    val deviceHash: String = "",
    val freeConversionsUsed: Int = 0,
    val firstUid: String = "",
    val lastUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val freeConversionsLeft: Int
        get() = (DEFAULT_FREE_CONVERSIONS - freeConversionsUsed).coerceAtLeast(0)
}

@Keep
@IgnoreExtraProperties
data class PaymentRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val userName: String = "",
    val amountInr: Int = 25,
    val durationDays: Int = 30,
    val proofImageBase64: String = "",
    val status: String = "pending",
    val rejectionReason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val decidedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppPricingConfig(
    val upiId: String = "6000309468@superyes",
    val payeeName: String = "Smart Printable",
    val priceInr: Int = 25,
    val originalPriceInr: Int = 199,
    val durationDays: Int = 30,
    val freePageLimit: Int = 100,
    val premiumPageLimit: Int = 600,
    val supportEmail: String = SUPPORT_EMAIL,
    val customQrBase64: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun normalized(): AppPricingConfig {
        val cleaned = supportEmail.trim()
        val resolvedEmail = if (
            cleaned.isBlank() ||
            cleaned.equals("digitaltoprintable@gmail.com", ignoreCase = true) ||
            cleaned.equals("saifulofficial607@gmail.com", ignoreCase = true)
        ) {
            SUPPORT_EMAIL
        } else {
            cleaned
        }
        return copy(supportEmail = resolvedEmail)
    }

    fun toFirestoreMap(): Map<String, Any> {
        val map = mutableMapOf<String, Any>(
            "upiId" to upiId.trim().take(100),
            "payeeName" to payeeName.trim().ifBlank { "Smart Printable" }.take(60),
            "priceInr" to priceInr.coerceIn(1, 9999),
            "originalPriceInr" to originalPriceInr.coerceIn(1, 9999),
            "durationDays" to durationDays.coerceIn(1, 365),
            "freePageLimit" to freePageLimit.coerceIn(1, 1000),
            "premiumPageLimit" to premiumPageLimit.coerceIn(1, 2000),
            "supportEmail" to supportEmail.trim().ifBlank { SUPPORT_EMAIL }.take(120),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (customQrBase64.isNotBlank()) {
            map["customQrBase64"] = customQrBase64.take(260_000)
        }
        return map
    }
}

class QuotaExceededException(message: String = "Free conversions finished. Upgrade to Premium to continue.") :
    Exception(message)
