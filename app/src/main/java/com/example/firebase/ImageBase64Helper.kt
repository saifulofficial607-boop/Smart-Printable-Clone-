package com.example.firebase

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageBase64Helper {

    private const val MAX_BASE64_CHARS = 240_000

    suspend fun compressUriToBase64(context: Context, uri: Uri, maxDimPx: Int = 720): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val origW = boundsOpts.outWidth.coerceAtLeast(1)
                val origH = boundsOpts.outHeight.coerceAtLeast(1)

                var sampleSize = 1
                while (max(origW / sampleSize, origH / sampleSize) > maxDimPx * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext null

                var working = scaleDownIfNeeded(decoded, maxDimPx)
                if (working !== decoded) decoded.recycle()

                try {
                    var quality = 78
                    var encoded = ""
                    repeat(6) {
                        val out = ByteArrayOutputStream()
                        working.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        val bytes = out.toByteArray()
                        encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                        if (encoded.length <= MAX_BASE64_CHARS) {
                            return@withContext encoded
                        }
                        if (quality > 42) {
                            quality -= 12
                        } else {
                            val smaller = scaleDownIfNeeded(
                                working,
                                (max(working.width, working.height) * 0.78f).roundToInt().coerceAtLeast(240)
                            )
                            if (smaller !== working) {
                                working.recycle()
                                working = smaller
                            }
                        }
                    }
                    encoded.takeIf { it.length in 100..255_000 }
                } finally {
                    working.recycle()
                }
            }.getOrNull()
        }

    fun decodeBase64ToBitmap(base64: String): Bitmap? {
        if (base64.isBlank()) return null
        return runCatching {
            val clean = base64.substringAfter("base64,", base64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val currentMax = max(src.width, src.height)
        if (currentMax <= maxDim) return src
        val ratio = maxDim.toFloat() / currentMax.toFloat()
        val targetW = (src.width * ratio).roundToInt().coerceAtLeast(64)
        val targetH = (src.height * ratio).roundToInt().coerceAtLeast(64)
        return Bitmap.createScaledBitmap(src, targetW, targetH, true)
    }
}
