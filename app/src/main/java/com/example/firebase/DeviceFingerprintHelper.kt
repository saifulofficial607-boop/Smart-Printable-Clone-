package com.example.firebase

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.security.MessageDigest

/**
 * Privacy-safe, Google Play compliant device fingerprint helper.
 * Computes a one-way SHA-256 hash of the app-scoped Android ID so raw hardware/device IDs
 * never leave the device while preventing multiple-Gmail free-trial farming on the same phone.
 */
object DeviceFingerprintHelper {

    private const val HASH_SALT = "smart_printable_device_quota_v1:"

    @SuppressLint("HardwareIds")
    fun getDeviceHash(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty().trim()
        val seed = androidId.ifBlank { "fallback_${context.packageName}" }
        return computeDeviceHash(seed)
    }

    internal fun computeDeviceHash(rawIdentifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((HASH_SALT + rawIdentifier.trim().lowercase()).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(64)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
