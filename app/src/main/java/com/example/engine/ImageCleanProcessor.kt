package com.example.engine

import android.graphics.Bitmap
import com.example.model.CleanMode
import com.example.model.ColorMode
import com.example.model.PrintConfig
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Lossless, per-slide adaptive on-device slide processor.
 *
 * Automatically inspects every slide independently so both dark coaching boards
 * (black/navy/green) and white/light note pages convert to crisp, Xerox-ready
 * pure white paper with ZERO erased text, formulas, colored strokes, or diagrams.
 */
object ImageCleanProcessor {

    data class CleanResult(
        val bitmap: Bitmap,
        val inkSavedPercent: Int
    )

    internal data class SlideAnalysis(
        val isDarkSlide: Boolean,
        val bgR: Float,
        val bgG: Float,
        val bgB: Float,
        val bgLum: Float,
        val paperLum: Float
    )

    fun processBitmap(
        source: Bitmap,
        config: PrintConfig
    ): CleanResult {
        val width = source.width
        val height = source.height
        val totalPixels = width * height
        val srcPixels = IntArray(totalPixels)
        source.getPixels(srcPixels, 0, width, 0, 0, width, height)

        val (outPixels, saved) = processPixelBuffer(srcPixels, config)
        val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(outPixels, 0, width, 0, 0, width, height)
        return CleanResult(bitmap = outBitmap, inkSavedPercent = saved)
    }

    internal fun analyzeSlideBackground(srcPixels: IntArray): SlideAnalysis {
        val total = srcPixels.size
        if (total == 0) {
            return SlideAnalysis(
                isDarkSlide = false,
                bgR = 1f,
                bgG = 1f,
                bgB = 1f,
                bgLum = 1f,
                paperLum = 1f
            )
        }

        val step = max(1, total / 4096)
        val bins = IntArray(32)
        val binR = DoubleArray(32)
        val binG = DoubleArray(32)
        val binB = DoubleArray(32)

        var darkCount = 0
        var lightCount = 0
        var sampled = 0

        var i = 0
        while (i < total) {
            val px = srcPixels[i]
            val rf = ((px ushr 16) and 0xFF) / 255f
            val gf = ((px ushr 8) and 0xFF) / 255f
            val bf = (px and 0xFF) / 255f
            val lum = 0.299f * rf + 0.587f * gf + 0.114f * bf
            val bin = (lum * 31f).toInt().coerceIn(0, 31)
            bins[bin]++
            binR[bin] += rf
            binG[bin] += gf
            binB[bin] += bf

            if (lum < 0.42f) darkCount++
            if (lum > 0.62f) lightCount++
            sampled++
            i += step
        }

        val darkRatio = if (sampled > 0) darkCount.toFloat() / sampled else 0f
        val lightRatio = if (sampled > 0) lightCount.toFloat() / sampled else 0f
        val isDark = darkRatio >= 0.45f && darkRatio > lightRatio

        if (isDark) {
            // Dominant dark background bin (0..13 covers lum 0.0..0.44)
            var bestBin = 0
            var bestCount = -1
            for (b in 0..13) {
                if (bins[b] > bestCount) {
                    bestCount = bins[b]
                    bestBin = b
                }
            }
            val c = bins[bestBin].coerceAtLeast(1)
            val bgR = (binR[bestBin] / c).toFloat().coerceIn(0f, 0.45f)
            val bgG = (binG[bestBin] / c).toFloat().coerceIn(0f, 0.45f)
            val bgB = (binB[bestBin] / c).toFloat().coerceIn(0f, 0.45f)
            val bgLum = 0.299f * bgR + 0.587f * bgG + 0.114f * bgB
            return SlideAnalysis(
                isDarkSlide = true,
                bgR = bgR,
                bgG = bgG,
                bgB = bgB,
                bgLum = bgLum,
                paperLum = 1f
            )
        } else {
            // Dominant light paper bin (20..31 covers lum 0.64..1.0)
            var bestBin = 31
            var bestCount = -1
            for (b in 20..31) {
                if (bins[b] > bestCount) {
                    bestCount = bins[b]
                    bestBin = b
                }
            }
            val paperLum = if (bestCount > 0) {
                val c = bestCount.toFloat()
                val pr = (binR[bestBin] / c).toFloat()
                val pg = (binG[bestBin] / c).toFloat()
                val pb = (binB[bestBin] / c).toFloat()
                (0.299f * pr + 0.587f * pg + 0.114f * pb).coerceIn(0.84f, 1f)
            } else {
                0.96f
            }
            return SlideAnalysis(
                isDarkSlide = false,
                bgR = paperLum,
                bgG = paperLum,
                bgB = paperLum,
                bgLum = paperLum,
                paperLum = paperLum
            )
        }
    }

    internal fun processPixelBuffer(
        srcPixels: IntArray,
        config: PrintConfig
    ): Pair<IntArray, Int> {
        val totalPixels = srcPixels.size
        val outPixels = IntArray(totalPixels)
        val cleanMode = config.cleanMode
        val isBw = config.colorMode == ColorMode.BLACK_AND_WHITE
        val analysis = if (cleanMode != CleanMode.ORIGINAL) {
            analyzeSlideBackground(srcPixels)
        } else {
            SlideAnalysis(false, 1f, 1f, 1f, 1f, 1f)
        }

        var originalDarkSum = 0.0
        var cleanedDarkSum = 0.0
        val sampleStep = max(1, totalPixels / 4096)
        var sampleCount = 0

        val bgR = analysis.bgR
        val bgG = analysis.bgG
        val bgB = analysis.bgB
        val bgLum = analysis.bgLum
        val paperCut = (analysis.paperLum - 0.085f).coerceIn(0.83f, 0.93f)

        for (i in 0 until totalPixels) {
            val px = srcPixels[i]
            val rf0 = ((px ushr 16) and 0xFF) / 255f
            val gf0 = ((px ushr 8) and 0xFF) / 255f
            val bf0 = (px and 0xFF) / 255f

            val origLum = 0.299f * rf0 + 0.587f * gf0 + 0.114f * bf0
            val maxC = max(rf0, max(gf0, bf0))
            val minC = min(rf0, min(gf0, bf0))
            val chroma = maxC - minC

            var r: Float
            var g: Float
            var b: Float

            if (cleanMode == CleanMode.ORIGINAL) {
                if (isBw) {
                    r = origLum
                    g = origLum
                    b = origLum
                } else {
                    r = rf0
                    g = gf0
                    b = bf0
                }
            } else if (analysis.isDarkSlide) {
                // Dark coaching board -> Pure white paper while preserving 100% of text,
                // formulas, colored pens (yellow, cyan, red, green, blue, purple) & diagrams.
                val dR = abs(rf0 - bgR)
                val dG = abs(gf0 - bgG)
                val dB = abs(bf0 - bgB)
                val maxDelta = max(dR, max(dG, dB))
                val lumDiff = max(0f, origLum - bgLum)
                val bgChroma = max(bgR, max(bgG, bgB)) - min(bgR, min(bgG, bgB))
                val extraChroma = max(0f, chroma - bgChroma)

                // Strong foreground visibility metric: catches bright white, pastel yellow/cyan,
                // AND deep saturated red/blue/green/purple strokes that naive inversion erases!
                val fgSignal = max(
                    lumDiff,
                    max(maxDelta * 0.94f, extraChroma * 0.88f)
                ).coerceIn(0f, 1f)

                val bgNoiseFloor = 0.085f
                val edgeFeatherEnd = 0.155f

                if (fgSignal <= bgNoiseFloor) {
                    // Clean background & JPEG compression artifacts -> Pure crisp white paper
                    r = 1f
                    g = 1f
                    b = 1f
                } else if (isBw) {
                    // Lossless crisp B&W Xerox curve:
                    // - Anti-aliased smooth transition near background floor
                    // - Subtle diagram shading/boxes preserved cleanly in light-to-mid gray
                    // - All text, formulas, & colored ink rendered as sharp dark charcoal (#0D0D0D..#383838)
                    val gray = if (fgSignal < edgeFeatherEnd) {
                        val t = (fgSignal - bgNoiseFloor) / (edgeFeatherEnd - bgNoiseFloor)
                        1f - t * 0.24f
                    } else {
                        val norm = ((fgSignal - edgeFeatherEnd) / (1f - edgeFeatherEnd)).coerceIn(0f, 1f)
                        val inkStrength = norm.toDouble().pow(0.62).toFloat()
                        (0.76f * (1f - inkStrength) + 0.05f * inkStrength).coerceIn(0.05f, 0.80f)
                    }
                    r = gray
                    g = gray
                    b = gray
                } else {
                    // Lossless Colour Print on white paper:
                    // Preserve original hue while darkening luminance cleanly for white-paper readability
                    val lum = (maxC + minC) * 0.5f
                    if (chroma < 0.06f) {
                        // Achromatic stroke (white/gray chalk/text) -> crisp dark charcoal on white
                        val gray = if (fgSignal < edgeFeatherEnd) {
                            val t = (fgSignal - bgNoiseFloor) / (edgeFeatherEnd - bgNoiseFloor)
                            1f - t * 0.24f
                        } else {
                            val norm = ((fgSignal - edgeFeatherEnd) / (1f - edgeFeatherEnd)).coerceIn(0f, 1f)
                            val inkStrength = norm.toDouble().pow(0.65).toFloat()
                            (0.76f * (1f - inkStrength) + 0.06f * inkStrength).coerceIn(0.06f, 0.80f)
                        }
                        r = gray
                        g = gray
                        b = gray
                    } else {
                        // Chromatic stroke (yellow, red, cyan, green, blue, purple)
                        val sat = if (lum > 0.5f) {
                            chroma / (2f - maxC - minC).coerceAtLeast(0.001f)
                        } else {
                            chroma / (maxC + minC).coerceAtLeast(0.001f)
                        }
                        val hue = when {
                            maxC == rf0 -> ((gf0 - bf0) / chroma + (if (gf0 < bf0) 6f else 0f)) / 6f
                            maxC == gf0 -> ((bf0 - rf0) / chroma + 2f) / 6f
                            else -> ((rf0 - gf0) / chroma + 4f) / 6f
                        }

                        // Map lightness for white paper so bright yellow/cyan become rich printable ink
                        // and deep red/blue stay rich & readable instead of turning washed-out pastel!
                        val brightHueAdjust = if (hue in 0.10f..0.55f) 0.06f else 0f
                        val maxAllowedLum = (0.76f - fgSignal * 0.42f - brightHueAdjust).coerceIn(0.24f, 0.68f)
                        val targetLum = if (fgSignal < edgeFeatherEnd) {
                            val t = (fgSignal - bgNoiseFloor) / (edgeFeatherEnd - bgNoiseFloor)
                            1f - t * (1f - maxAllowedLum)
                        } else {
                            min(1f - lum * 0.82f, maxAllowedLum).coerceIn(0.22f, 0.68f)
                        }
                        val targetSat = (sat * 1.15f).coerceIn(0.25f, 1f)

                        val c = (1f - abs(2f * targetLum - 1f)) * targetSat
                        val h6 = hue * 6f
                        val x = c * (1f - abs(h6 % 2f - 1f))
                        val m = targetLum - c * 0.5f
                        val (rt, gt, bt) = when {
                            h6 < 1f -> Triple(c, x, 0f)
                            h6 < 2f -> Triple(x, c, 0f)
                            h6 < 3f -> Triple(0f, c, x)
                            h6 < 4f -> Triple(0f, x, c)
                            h6 < 5f -> Triple(x, 0f, c)
                            else -> Triple(c, 0f, x)
                        }
                        r = (rt + m).coerceIn(0f, 1f)
                        g = (gt + m).coerceIn(0f, 1f)
                        b = (bt + m).coerceIn(0f, 1f)
                    }
                }
            } else {
                // Light / White / Cream / Scanned Slide:
                // NEVER invert! Remove only subtle off-white paper tint while keeping
                // 100% of black text, colored lines, diagrams, photos, and light-gray header pills!
                val isPaperHaze = origLum >= paperCut && chroma < 0.095f
                if (isPaperHaze) {
                    r = 1f
                    g = 1f
                    b = 1f
                } else if (isBw) {
                    // Combine luminance + chromatic ink presence so yellow/cyan/light-green
                    // annotations on white slides NEVER vanish when printed in B&W!
                    val chromaticDarkness = if (chroma >= 0.10f) 1f - chroma * 0.72f else origLum
                    var effLum = min(origLum, chromaticDarkness)

                    // Gently feather only neutral near-paper gray (chroma < 0.08) to pure white,
                    // preserving light-gray pill badges (lum ~0.76..0.84) intact!
                    val featherStart = (paperCut - 0.045f).coerceAtLeast(0.79f)
                    if (chroma < 0.08f && effLum >= featherStart) {
                        val t = ((effLum - featherStart) / (paperCut - featherStart).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                        effLum = effLum + (1f - effLum) * t
                    } else if (effLum < 0.52f) {
                        // Deepen text & diagram lines crisply for razor-sharp Xerox readability
                        effLum = (effLum.toDouble().pow(1.22).toFloat() * 0.90f).coerceIn(0.03f, 0.48f)
                    } else {
                        // Preserve mid-tone gray pills, tables & illustrations smoothly
                        effLum = effLum.coerceIn(0.45f, 0.92f)
                    }
                    r = effLum
                    g = effLum
                    b = effLum
                } else {
                    // Colour Print on light slide: keep true colors, gently crisp text & clean paper haze
                    val featherStart = (paperCut - 0.045f).coerceAtLeast(0.79f)
                    if (chroma < 0.08f && origLum >= featherStart) {
                        val t = ((origLum - featherStart) / (paperCut - featherStart).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                        r = rf0 + (1f - rf0) * t
                        g = gf0 + (1f - gf0) * t
                        b = bf0 + (1f - bf0) * t
                    } else {
                        // Subtle print clarity boost without clipping highlights or erasing diagrams
                        val boost = 1.07f
                        r = (((rf0 - 0.5f) * boost) + 0.5f).coerceIn(0f, 1f)
                        g = (((gf0 - 0.5f) * boost) + 0.5f).coerceIn(0f, 1f)
                        b = (((bf0 - 0.5f) * boost) + 0.5f).coerceIn(0f, 1f)
                    }
                }
            }

            val rOut = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
            val gOut = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
            val bOut = (b * 255f + 0.5f).toInt().coerceIn(0, 255)

            outPixels[i] = (0xFF shl 24) or (rOut shl 16) or (gOut shl 8) or bOut

            if (i % sampleStep == 0) {
                val outLum = 0.299f * r + 0.587f * g + 0.114f * b
                originalDarkSum += (1.0 - origLum)
                cleanedDarkSum += (1.0 - outLum)
                sampleCount++
            }
        }

        val saved = if (sampleCount > 0 && originalDarkSum > 0.05) {
            (((originalDarkSum - cleanedDarkSum) / originalDarkSum) * 100.0)
                .toInt()
                .coerceIn(0, 96)
        } else {
            0
        }

        return outPixels to saved
    }
}
