package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.example.model.LayoutPreset
import com.example.model.NoteLineStyle
import com.example.model.PrintConfig
import com.example.model.ReadingOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/**
 * Unified WYSIWYG A4/Letter/Legal sheet layout renderer.
 * Guarantees 100% aspect-ratio-preserving slide fitting (ZERO left/right/top/bottom cropping)
 * and tight, balanced page utilization across 1, 2, 3, 4, 6, 8, 10, 12+ slides per sheet.
 */
object SheetLayoutComposer {

    /**
     * Pure-Kotlin aspect-preserving FIT_CENTER geometry helper (unit-testable on JVM).
     * Returns [left, top, right, bottom] guaranteed to lie strictly within the slot bounds.
     */
    internal fun computeFittedSlideBounds(
        slotLeft: Float,
        slotTop: Float,
        slotRight: Float,
        slotBottom: Float,
        slideWidth: Float,
        slideHeight: Float
    ): FloatArray {
        val sw = (slotRight - slotLeft).coerceAtLeast(1f)
        val sh = (slotBottom - slotTop).coerceAtLeast(1f)
        val bw = slideWidth.coerceAtLeast(1f)
        val bh = slideHeight.coerceAtLeast(1f)
        val fitScale = min(sw / bw, sh / bh)
        val drawW = bw * fitScale
        val drawH = bh * fitScale
        val left = slotLeft + (sw - drawW) * 0.5f
        val top = slotTop + (sh - drawH) * 0.5f
        return floatArrayOf(left, top, left + drawW, top + drawH)
    }

    /**
     * Computes optimal grid slot coordinates for [slideCount] slides inside [bounds],
     * tightly centering the grid when slides leave spare vertical/horizontal room
     * so there are no awkward giant blank gaps and zero clipped edges.
     */
    internal fun computeTightGridSlots(
        boundsLeft: Float,
        boundsTop: Float,
        boundsRight: Float,
        boundsBottom: Float,
        rows: Int,
        cols: Int,
        gap: Float,
        typicalSlideAspect: Float
    ): List<FloatArray> {
        val safeRows = rows.coerceAtLeast(1)
        val safeCols = cols.coerceAtLeast(1)
        val availW = (boundsRight - boundsLeft).coerceAtLeast(1f)
        val availH = (boundsBottom - boundsTop).coerceAtLeast(1f)

        val maxCellW = (availW - gap * (safeCols - 1)) / safeCols.toFloat()
        val maxCellH = (availH - gap * (safeRows - 1)) / safeRows.toFloat()

        // Measure the tight fitted dimensions of a typical slide inside maxCellW x maxCellH
        val aspect = typicalSlideAspect.coerceIn(0.45f, 3.0f)
        val fittedW = min(maxCellW, maxCellH * aspect)
        val fittedH = min(maxCellH, maxCellW / aspect)

        // Pack tightly with clean, balanced margins around the entire grid block
        val totalGridW = fittedW * safeCols + gap * (safeCols - 1)
        val totalGridH = fittedH * safeRows + gap * (safeRows - 1)
        val startX = boundsLeft + (availW - totalGridW) * 0.5f
        val startY = boundsTop + (availH - totalGridH) * 0.5f

        val slots = ArrayList<FloatArray>(safeRows * safeCols)
        for (r in 0 until safeRows) {
            for (c in 0 until safeCols) {
                val l = startX + c * (fittedW + gap)
                val t = startY + r * (fittedH + gap)
                slots.add(floatArrayOf(l, t, l + fittedW, t + fittedH))
            }
        }
        return slots
    }

    fun renderSheetToCanvas(
        canvas: Canvas,
        sheetWidthPx: Float,
        sheetHeightPx: Float,
        slides: List<Bitmap>,
        config: PrintConfig,
        sheetIndex: Int,
        totalSheets: Int
    ) {
        val scale = sheetWidthPx / config.sheetWidthPt().toFloat()

        // Pure crisp printable white paper background
        canvas.drawColor(Color.WHITE)

        val margin = config.outerMarginPt * scale
        val gap = config.slideGapPt * scale
        val hasHeader = config.headerTitle.isNotBlank()
        val headerHeight = if (hasHeader) 20f * scale else 0f
        val footerHeight = if (config.showPageNumbers) 15f * scale else 0f

        val contentRect = RectF(
            margin,
            margin + headerHeight,
            sheetWidthPx - margin,
            sheetHeightPx - margin - footerHeight
        )

        if (hasHeader) {
            drawHeader(canvas, config, margin, sheetWidthPx - margin, margin + 13f * scale, scale)
        }

        when (config.preset) {
            LayoutPreset.QUICK_NOTE_3_SIDE -> {
                drawQuickNote3Side(canvas, contentRect, slides, config, gap, scale)
            }
            LayoutPreset.QUICK_NOTE_4_RIGHT -> {
                drawQuickNote4Right(canvas, contentRect, slides, config, gap, scale)
            }
            LayoutPreset.QUICK_NOTE_6_BOTTOM -> {
                drawQuickNote6Bottom(canvas, contentRect, slides, config, gap, scale)
            }
            LayoutPreset.BOOK_2_SPREAD -> {
                drawStandardGrid(canvas, contentRect, slides, 1, 2, config, gap, scale)
                drawCenterFoldGuide(canvas, contentRect, scale)
            }
            else -> {
                drawStandardGrid(
                    canvas = canvas,
                    bounds = contentRect,
                    slides = slides,
                    rows = config.effectiveRows,
                    cols = config.effectiveCols,
                    config = config,
                    gap = gap,
                    scale = scale
                )
            }
        }

        if (config.showPageNumbers) {
            drawFooter(canvas, sheetIndex, totalSheets, sheetWidthPx, sheetHeightPx - margin * 0.40f, scale)
        }
    }

    private fun drawStandardGrid(
        canvas: Canvas,
        bounds: RectF,
        slides: List<Bitmap>,
        rows: Int,
        cols: Int,
        config: PrintConfig,
        gap: Float,
        scale: Float
    ) {
        if (slides.isEmpty()) return

        // Use median aspect ratio of slides on this sheet so mixed-orientation slides still fit cleanly
        val typicalAspect = slides
            .map { it.width.toFloat().coerceAtLeast(1f) / it.height.toFloat().coerceAtLeast(1f) }
            .sorted()[slides.size / 2]

        val slots = computeTightGridSlots(
            boundsLeft = bounds.left,
            boundsTop = bounds.top,
            boundsRight = bounds.right,
            boundsBottom = bounds.bottom,
            rows = rows,
            cols = cols,
            gap = gap,
            typicalSlideAspect = typicalAspect
        )

        for (slotIndex in slides.indices) {
            val row: Int
            val col: Int
            if (config.readingOrder == ReadingOrder.ROW_FIRST) {
                row = slotIndex / cols
                col = slotIndex % cols
            } else {
                col = slotIndex / rows
                row = slotIndex % rows
            }
            if (row >= rows || col >= cols) break

            val idx = row * cols + col
            val s = slots.getOrNull(idx) ?: break
            val slotRect = RectF(s[0], s[1], s[2], s[3])
            drawFittedSlide(canvas, slides[slotIndex], slotRect, config.showBorders, scale)
        }
    }

    private fun drawQuickNote3Side(
        canvas: Canvas,
        bounds: RectF,
        slides: List<Bitmap>,
        config: PrintConfig,
        gap: Float,
        scale: Float
    ) {
        val rows = 3
        val slideColWidth = (bounds.width() - gap) * 0.56f
        val noteColLeft = bounds.left + slideColWidth + gap
        val noteColWidth = bounds.right - noteColLeft
        val rowHeight = (bounds.height() - gap * (rows - 1)) / rows.toFloat()

        for (r in 0 until rows) {
            val top = bounds.top + r * (rowHeight + gap)
            val slideRect = RectF(bounds.left, top, bounds.left + slideColWidth, top + rowHeight)
            val noteRect = RectF(noteColLeft, top, noteColLeft + noteColWidth, top + rowHeight)

            if (r < slides.size) {
                drawFittedSlide(canvas, slides[r], slideRect, config.showBorders, scale)
            }
            drawNoteBox(
                canvas = canvas,
                rect = noteRect,
                title = "NOTES · SLIDE ${r + 1}",
                showDate = r == 0 && config.showDateStamp,
                lineStyle = config.noteLineStyle,
                scale = scale
            )
        }
    }

    private fun drawQuickNote4Right(
        canvas: Canvas,
        bounds: RectF,
        slides: List<Bitmap>,
        config: PrintConfig,
        gap: Float,
        scale: Float
    ) {
        val slideAreaWidth = (bounds.width() - gap) * 0.62f
        val noteLeft = bounds.left + slideAreaWidth + gap
        val slideAreaRect = RectF(bounds.left, bounds.top, bounds.left + slideAreaWidth, bounds.bottom)
        val noteRect = RectF(noteLeft, bounds.top, bounds.right, bounds.bottom)

        val isPortrait = bounds.height() >= bounds.width()
        val rows = if (isPortrait) 4 else 2
        val cols = if (isPortrait) 1 else 2

        drawStandardGrid(canvas, slideAreaRect, slides.take(4), rows, cols, config, gap * 0.85f, scale)

        drawNoteBox(
            canvas = canvas,
            rect = noteRect,
            title = "QUICK NOTES",
            showDate = config.showDateStamp,
            lineStyle = config.noteLineStyle,
            scale = scale
        )
    }

    private fun drawQuickNote6Bottom(
        canvas: Canvas,
        bounds: RectF,
        slides: List<Bitmap>,
        config: PrintConfig,
        gap: Float,
        scale: Float
    ) {
        val slideAreaHeight = (bounds.height() - gap) * 0.74f
        val slideRect = RectF(bounds.left, bounds.top, bounds.right, bounds.top + slideAreaHeight)
        val noteRect = RectF(bounds.left, slideRect.bottom + gap, bounds.right, bounds.bottom)

        drawStandardGrid(canvas, slideRect, slides.take(6), 3, 2, config, gap * 0.85f, scale)

        drawNoteBox(
            canvas = canvas,
            rect = noteRect,
            title = "KEY FORMULAS & SUMMARY NOTES",
            showDate = config.showDateStamp,
            lineStyle = config.noteLineStyle,
            scale = scale
        )
    }

    private fun drawFittedSlide(
        canvas: Canvas,
        bitmap: Bitmap,
        slotRect: RectF,
        showBorder: Boolean,
        scale: Float
    ) {
        val fitted = computeFittedSlideBounds(
            slotLeft = slotRect.left,
            slotTop = slotRect.top,
            slotRight = slotRect.right,
            slotBottom = slotRect.bottom,
            slideWidth = bitmap.width.toFloat(),
            slideHeight = bitmap.height.toFloat()
        )
        val destRect = RectF(fitted[0], fitted[1], fitted[2], fitted[3])

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, Rect(0, 0, bitmap.width, bitmap.height), destRect, paint)

        if (showBorder) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(176, 184, 198)
                style = Paint.Style.STROKE
                strokeWidth = (0.8f * scale).coerceAtLeast(1f)
            }
            canvas.drawRect(destRect, borderPaint)
        }
    }

    private fun drawNoteBox(
        canvas: Canvas,
        rect: RectF,
        title: String,
        showDate: Boolean,
        lineStyle: NoteLineStyle,
        scale: Float
    ) {
        val corner = 4f * scale
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(150, 162, 180)
            style = Paint.Style.STROKE
            strokeWidth = (0.9f * scale).coerceAtLeast(1f)
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 253, 255)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, corner, corner, bgPaint)
        canvas.drawRoundRect(rect, corner, corner, borderPaint)

        val headerH = 17f * scale
        val headerBar = RectF(rect.left, rect.top, rect.right, (rect.top + headerH).coerceAtMost(rect.bottom))
        val headerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(238, 242, 249)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(headerBar, corner, corner, headerBg)
        canvas.drawLine(rect.left, headerBar.bottom, rect.right, headerBar.bottom, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 60, 88)
            textSize = (7.2f * scale).coerceAtLeast(7f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(
            title,
            rect.left + 6f * scale,
            rect.top + headerH * 0.68f,
            titlePaint
        )

        if (showDate) {
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(95, 108, 130)
                textSize = (6.6f * scale).coerceAtLeast(6.5f)
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(
                "DATE: ___/___/___",
                rect.right - 6f * scale,
                rect.top + headerH * 0.68f,
                datePaint
            )
        }

        val innerTop = headerBar.bottom + 8f * scale
        val innerBottom = rect.bottom - 6f * scale
        val innerLeft = rect.left + 7f * scale
        val innerRight = rect.right - 7f * scale
        if (innerBottom <= innerTop || innerRight <= innerLeft) return

        val lineSpacing = 15f * scale
        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(208, 216, 228)
            strokeWidth = (0.65f * scale).coerceAtLeast(0.8f)
        }

        when (lineStyle) {
            NoteLineStyle.RULED -> {
                var y = innerTop + lineSpacing * 0.5f
                while (y < innerBottom) {
                    canvas.drawLine(innerLeft, y, innerRight, y, guidePaint)
                    y += lineSpacing
                }
            }
            NoteLineStyle.DOTTED -> {
                val dotRadius = (0.9f * scale).coerceAtLeast(1f)
                val dotSpacing = 13f * scale
                var y = innerTop + 4f * scale
                while (y < innerBottom) {
                    var x = innerLeft + 2f * scale
                    while (x < innerRight) {
                        canvas.drawCircle(x, y, dotRadius, guidePaint)
                        x += dotSpacing
                    }
                    y += dotSpacing
                }
            }
            NoteLineStyle.GRID -> {
                val cell = 13f * scale
                var y = innerTop
                while (y <= innerBottom) {
                    canvas.drawLine(innerLeft, y, innerRight, y, guidePaint)
                    y += cell
                }
                var x = innerLeft
                while (x <= innerRight) {
                    canvas.drawLine(x, innerTop, x, innerBottom, guidePaint)
                    x += cell
                }
            }
            NoteLineStyle.BLANK -> Unit
        }
    }

    private fun drawCenterFoldGuide(canvas: Canvas, bounds: RectF, scale: Float) {
        val midX = bounds.centerX()
        val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(185, 196, 212)
            strokeWidth = (0.75f * scale).coerceAtLeast(1f)
            pathEffect = DashPathEffect(floatArrayOf(4f * scale, 4f * scale), 0f)
        }
        canvas.drawLine(midX, bounds.top, midX, bounds.bottom, dashPaint)
    }

    private fun drawHeader(
        canvas: Canvas,
        config: PrintConfig,
        left: Float,
        right: Float,
        baselineY: Float,
        scale: Float
    ) {
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(32, 46, 72)
            textSize = (9.5f * scale).coerceAtLeast(8f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(config.headerTitle, left, baselineY, titlePaint)

        if (config.showDateStamp) {
            val today = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
            val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(100, 112, 132)
                textSize = (8f * scale).coerceAtLeast(7f)
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(today, right, baselineY, datePaint)
        }

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(214, 222, 234)
            strokeWidth = (0.7f * scale).coerceAtLeast(0.8f)
        }
        canvas.drawLine(left, baselineY + 4f * scale, right, baselineY + 4f * scale, rulePaint)
    }

    private fun drawFooter(
        canvas: Canvas,
        sheetIndex: Int,
        totalSheets: Int,
        sheetWidthPx: Float,
        baselineY: Float,
        scale: Float
    ) {
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(112, 122, 140)
            textSize = (7.2f * scale).coerceAtLeast(7f)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Page ${sheetIndex + 1} of $totalSheets", sheetWidthPx * 0.5f, baselineY, footerPaint)
    }
}
