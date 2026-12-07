package com.example

import com.example.engine.ImageCleanProcessor
import com.example.engine.SheetLayoutComposer
import com.example.firebase.ADMIN_EMAIL
import com.example.firebase.AppPricingConfig
import com.example.firebase.DeviceFingerprintHelper
import com.example.firebase.SUPPORT_EMAIL
import com.example.firebase.UserAccount
import com.example.firebase.computeEffectiveFreeConversionsLeft
import com.example.model.CleanMode
import com.example.model.ColorMode
import com.example.model.LayoutPreset
import com.example.model.PrintConfig
import com.example.model.SourcePageItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SmartPrintableEngineTest {

    private fun rgb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }

    private fun lum(px: Int): Int {
        val r = (px ushr 16) and 0xFF
        val g = (px ushr 8) and 0xFF
        val b = px and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b).toInt()
    }

    @Test
    fun `layout calculations handle preset and custom grids up to 30 slides per sheet`() {
        val sixSlideConfig = PrintConfig(preset = LayoutPreset.SLIDES_6)
        assertEquals(6, sixSlideConfig.slidesPerSheet)
        assertEquals(2, sixSlideConfig.calculateOutputSheetCount(12))
        assertEquals(83, sixSlideConfig.calculatePaperSavedPercent(12))

        val eightSlideConfig = PrintConfig(preset = LayoutPreset.SLIDES_8)
        assertEquals(8, eightSlideConfig.slidesPerSheet)
        assertEquals(2, eightSlideConfig.calculateOutputSheetCount(16))
        assertEquals(87, eightSlideConfig.calculatePaperSavedPercent(16))

        val custom30Config = PrintConfig(
            preset = LayoutPreset.CUSTOM,
            customRows = 6,
            customCols = 5
        )
        assertEquals(30, custom30Config.slidesPerSheet)
        assertEquals(2, custom30Config.calculateOutputSheetCount(45))
        assertTrue(custom30Config.calculatePaperSavedPercent(60) >= 95)
    }

    @Test
    fun `multi-PDF page indexing and blank note insertion preserve sequence`() {
        val mergedPages = listOf(
            SourcePageItem(originalIndex = 0, sourceFileIndex = 0, pageIndexInFile = 0, sourceFileLabel = "F1"),
            SourcePageItem(originalIndex = 1, sourceFileIndex = 0, pageIndexInFile = 1, sourceFileLabel = "F1"),
            SourcePageItem(originalIndex = -1, isBlankNote = true),
            SourcePageItem(originalIndex = 2, sourceFileIndex = 1, pageIndexInFile = 0, sourceFileLabel = "F2", isIncluded = false),
            SourcePageItem(originalIndex = 3, sourceFileIndex = 1, pageIndexInFile = 1, sourceFileLabel = "F2")
        )

        val included = mergedPages.filter { it.isIncluded }
        val removed = mergedPages.count { !it.isIncluded && !it.isBlankNote }
        val blanks = mergedPages.count { it.isBlankNote && it.isIncluded }

        assertEquals(4, included.size)
        assertEquals(1, removed)
        assertEquals(1, blanks)
        assertEquals("F1", included[0].sourceFileLabel)
        assertTrue(included[2].isBlankNote)
        assertEquals("F2", included[3].sourceFileLabel)
    }

    @Test
    fun `lossless dark board clean preserves white text and ALL colored formulas without erasing any stroke`() {
        val darkBg = rgb(15, 23, 42)          // Dark slate coaching board
        val whiteText = rgb(255, 255, 255)    // White chalk/text
        val yellowFormula = rgb(250, 204, 21) // Yellow highlight
        val cyanArrow = rgb(34, 211, 238)     // Cyan diagram arrow
        val redEmphasis = rgb(239, 68, 68)    // Red box/heading
        val royalBlue = rgb(37, 99, 235)      // Deep blue label (previously erased!)
        val greenGraph = rgb(34, 197, 94)     // Green curve

        // Realistic dark slide: 90% dark board + 10% colored/white ink
        val pixels = IntArray(100) { darkBg }
        pixels[90] = whiteText
        pixels[91] = yellowFormula
        pixels[92] = cyanArrow
        pixels[93] = redEmphasis
        pixels[94] = royalBlue
        pixels[95] = greenGraph

        val bwCfg = PrintConfig(cleanMode = CleanMode.DEEP_CLEAN, colorMode = ColorMode.BLACK_AND_WHITE)
        val (bwOut, _) = ImageCleanProcessor.processPixelBuffer(pixels, bwCfg)

        // Background must be pure crisp white
        assertTrue("Background should be pure white, got ${lum(bwOut[0])}", lum(bwOut[0]) >= 252)

        // ZERO erased strokes: every single ink color must render dark & clearly printable (<= 115)
        assertTrue("White text vanished! lum=${lum(bwOut[90])}", lum(bwOut[90]) <= 50)
        assertTrue("Yellow formula vanished! lum=${lum(bwOut[91])}", lum(bwOut[91]) <= 95)
        assertTrue("Cyan arrow vanished! lum=${lum(bwOut[92])}", lum(bwOut[92]) <= 95)
        assertTrue("Red emphasis vanished! lum=${lum(bwOut[93])}", lum(bwOut[93]) <= 105)
        assertTrue("Royal blue label vanished! lum=${lum(bwOut[94])}", lum(bwOut[94]) <= 115)
        assertTrue("Green graph vanished! lum=${lum(bwOut[95])}", lum(bwOut[95]) <= 115)

        // Colour print mode must also preserve white background and visible colored strokes
        val colCfg = PrintConfig(cleanMode = CleanMode.DEEP_CLEAN, colorMode = ColorMode.COLOR)
        val (colOut, _) = ImageCleanProcessor.processPixelBuffer(pixels, colCfg)
        assertTrue("Colour bg should be white, got ${lum(colOut[0])}", lum(colOut[0]) >= 252)
        assertTrue("Colour yellow stroke washed out! lum=${lum(colOut[91])}", lum(colOut[91]) <= 160)
        assertTrue("Colour red stroke washed out! lum=${lum(colOut[93])}", lum(colOut[93]) <= 160)
    }

    @Test
    fun `lossless white paper slide never inverts and keeps black text, gray pill, and diagrams crisp`() {
        val offWhitePaper = rgb(245, 246, 248) // Typical digital note paper
        val blackText = rgb(20, 20, 24)        // Handwritten formula
        val grayPill = rgb(206, 208, 214)      // Header pill like "TRIGONOMETRY"
        val blueDiagram = rgb(37, 99, 235)     // Triangle diagram line
        val yellowNote = rgb(250, 204, 21)     // Yellow annotation on white paper

        val pixels = IntArray(100) { offWhitePaper }
        pixels[90] = blackText
        pixels[91] = grayPill
        pixels[92] = blueDiagram
        pixels[93] = yellowNote

        val cfg = PrintConfig(cleanMode = CleanMode.DEEP_CLEAN, colorMode = ColorMode.BLACK_AND_WHITE)
        val (out, _) = ImageCleanProcessor.processPixelBuffer(pixels, cfg)

        // Paper stays pure white (NOT inverted to black!)
        assertTrue("White slide paper should remain pure white, got ${lum(out[0])}", lum(out[0]) >= 252)
        // Black handwriting stays crisp dark charcoal
        assertTrue("Black text should stay crisp dark, got ${lum(out[90])}", lum(out[90]) <= 35)
        // Gray pill stays visible soft light-gray (neither black nor vanished white)
        val pillL = lum(out[91])
        assertTrue("Gray pill should remain visible soft gray (160..240), got $pillL", pillL in 160..242)
        // Blue & yellow annotations stay visible in B&W Xerox output
        assertTrue("Blue diagram vanished! lum=${lum(out[92])}", lum(out[92]) <= 120)
        assertTrue("Yellow annotation on white paper vanished! lum=${lum(out[93])}", lum(out[93]) <= 145)
    }

    @Test
    fun `sheet layout composer guarantees zero cropping and aspect preservation across 3, 4, 6, and 8 slides`() {
        val presets = listOf(
            LayoutPreset.SLIDES_3,
            LayoutPreset.SLIDES_4,
            LayoutPreset.SLIDES_6,
            LayoutPreset.SLIDES_8,
            LayoutPreset.SLIDES_12
        )
        val slideW = 1920f
        val slideH = 1080f
        val expectedAspect = slideW / slideH

        for (preset in presets) {
            val cfg = PrintConfig(preset = preset, orientation = preset.defaultOrientation)
            val boundsLeft = cfg.outerMarginPt
            val boundsTop = cfg.outerMarginPt
            val boundsRight = cfg.sheetWidthPt() - cfg.outerMarginPt
            val boundsBottom = cfg.sheetHeightPt() - cfg.outerMarginPt - 15f

            val slots = SheetLayoutComposer.computeTightGridSlots(
                boundsLeft = boundsLeft,
                boundsTop = boundsTop,
                boundsRight = boundsRight,
                boundsBottom = boundsBottom,
                rows = cfg.effectiveRows,
                cols = cfg.effectiveCols,
                gap = cfg.slideGapPt,
                typicalSlideAspect = expectedAspect
            )
            assertEquals(cfg.slidesPerSheet, slots.size)

            for (slot in slots) {
                val fitted = SheetLayoutComposer.computeFittedSlideBounds(
                    slotLeft = slot[0],
                    slotTop = slot[1],
                    slotRight = slot[2],
                    slotBottom = slot[3],
                    slideWidth = slideW,
                    slideHeight = slideH
                )
                assertTrue("Left clipped on $preset", fitted[0] >= boundsLeft - 0.5f)
                assertTrue("Top clipped on $preset", fitted[1] >= boundsTop - 0.5f)
                assertTrue("Right clipped on $preset", fitted[2] <= boundsRight + 0.5f)
                assertTrue("Bottom clipped on $preset", fitted[3] <= boundsBottom + 0.5f)

                val drawnAspect = (fitted[2] - fitted[0]) / (fitted[3] - fitted[1])
                assertTrue(
                    "Aspect ratio distorted on $preset: expected $expectedAspect, got $drawnAspect",
                    abs(drawnAspect - expectedAspect) < 0.02f
                )
            }
        }
    }

    @Test
    fun `device verification blocks multi-Gmail free trial farming while keeping Premium unlimited`() {
        val hash1 = DeviceFingerprintHelper.computeDeviceHash("android_id_demo_12345")
        val hash2 = DeviceFingerprintHelper.computeDeviceHash("android_id_demo_12345")
        assertEquals(64, hash1.length)
        assertEquals(hash1, hash2)
        assertTrue(hash1.matches(Regex("^[a-f0-9]{64}$")))

        // Gmail A used 2 free conversions on this device -> Switching to brand-new Gmail B (2 account free left)
        // MUST still yield 0 effective free conversions!
        assertEquals(0, computeEffectiveFreeConversionsLeft(accountFreeLeft = 2, deviceFreeUsed = 2))
        assertEquals(1, computeEffectiveFreeConversionsLeft(accountFreeLeft = 2, deviceFreeUsed = 1))
        assertEquals(0, computeEffectiveFreeConversionsLeft(accountFreeLeft = 0, deviceFreeUsed = 0))

        // Active Premium user ALWAYS retains conversion access even if device free trial was already used
        val premiumAccount = UserAccount(
            userId = "pro_user",
            freeConversionsLeft = 0,
            premiumUntilMs = System.currentTimeMillis() + 86_400_000L * 15
        )
        assertTrue(premiumAccount.hasActivePremium)
        assertTrue(premiumAccount.hasConversionAccess)
    }

    @Test
    fun `official admin and support email use smartprintableofficial and normalize legacy emails`() {
        assertEquals("smartprintableofficial@gmail.com", ADMIN_EMAIL)
        assertEquals("smartprintableofficial@gmail.com", SUPPORT_EMAIL)
        assertEquals("smartprintableofficial@gmail.com", AppPricingConfig().supportEmail)
        assertEquals(
            "smartprintableofficial@gmail.com",
            AppPricingConfig(supportEmail = "digitaltoprintable@gmail.com").normalized().supportEmail
        )
        assertEquals(
            "smartprintableofficial@gmail.com",
            AppPricingConfig(supportEmail = "saifulofficial607@gmail.com").normalized().supportEmail
        )
        assertFalse(ADMIN_EMAIL.contains("saiful", ignoreCase = true))
    }
}
