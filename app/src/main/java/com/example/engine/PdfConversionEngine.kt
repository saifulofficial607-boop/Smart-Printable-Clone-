package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.model.PdfSourceFile
import com.example.model.PrintConfig
import com.example.model.SourceDocument
import com.example.model.SourcePageItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class LoadedDocumentInfo(
    val source: SourceDocument,
    val pages: List<SourcePageItem>,
    val isMostlyDarkBoard: Boolean
)

data class InspectedPdfEntry(
    val file: PdfSourceFile,
    val coverThumb: Bitmap?
)

data class ExportedPdfResult(
    val title: String,
    val pdfFile: File,
    val thumbnailFile: File?,
    val sourcePageCount: Int,
    val outputSheetCount: Int,
    val fileSizeBytes: Long,
    val paperSavedPercent: Int,
    val inkSavedPercent: Int
)

/**
 * Thread-safe on-device PDF rendering, multi-PDF merging, preview generation, and printable PDF export engine.
 */
class PdfConversionEngine(private val context: Context) {

    private val rendererMutex = Mutex()
    private var activePfd: ParcelFileDescriptor? = null
    private var activeRenderer: PdfRenderer? = null
    private var activePdfUri: Uri? = null

    suspend fun inspectSinglePdfFile(uri: Uri): InspectedPdfEntry = withContext(Dispatchers.IO) {
        val rawName = queryDisplayName(uri) ?: "Lecture.pdf"
        val cleanName = rawName.removeSuffix(".pdf").removeSuffix(".PDF")
        val aspectRatios = mutableListOf<Float>()
        var portraitCount = 0
        var isDark = false
        var coverThumb: Bitmap? = null

        rendererMutex.withLock {
            openPdfRendererLocked(uri)
            val renderer = activeRenderer ?: error("Unable to open PDF file")
            val count = renderer.pageCount
            for (i in 0 until count) {
                renderer.openPage(i).use { page ->
                    val w = page.width.coerceAtLeast(1)
                    val h = page.height.coerceAtLeast(1)
                    if (h > w) portraitCount++
                    aspectRatios.add(w.toFloat() / h.toFloat())
                    if (i == 0) {
                        val thumbW = 280
                        val thumbH = (280f * h / w).roundToInt().coerceIn(130, 380)
                        val bmp = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        isDark = detectDarkBackground(bmp)
                        coverThumb = bmp
                    }
                }
            }
        }

        val entry = PdfSourceFile(
            id = UUID.randomUUID().toString(),
            uri = uri,
            displayName = cleanName,
            pageCount = aspectRatios.size,
            isPortraitDocument = portraitCount > aspectRatios.size / 2,
            isMostlyDarkBoard = isDark,
            pageAspectRatios = aspectRatios
        )
        InspectedPdfEntry(file = entry, coverThumb = coverThumb)
    }

    fun buildMultiPdfDocument(files: List<PdfSourceFile>): LoadedDocumentInfo {
        val pages = mutableListOf<SourcePageItem>()
        var globalIdx = 0
        files.forEachIndexed { fileIdx, pdf ->
            val shortLabel = if (files.size > 1) "F${fileIdx + 1}" else ""
            for (p in 0 until pdf.pageCount) {
                val ratio = pdf.pageAspectRatios.getOrElse(p) { 16f / 9f }
                pages.add(
                    SourcePageItem(
                        originalIndex = globalIdx++,
                        isIncluded = true,
                        aspectRatio = ratio,
                        isBlankNote = false,
                        sourceFileIndex = fileIdx,
                        pageIndexInFile = p,
                        sourceFileLabel = shortLabel
                    )
                )
            }
        }
        val title = when (files.size) {
            0 -> "Notes"
            1 -> files.first().displayName
            else -> "${files.first().displayName}_+${files.size - 1}_PDFs"
        }
        val isDark = files.any { it.isMostlyDarkBoard }
        return LoadedDocumentInfo(
            source = SourceDocument.MultiPdf(files = files, displayName = title),
            pages = pages,
            isMostlyDarkBoard = isDark
        )
    }

    suspend fun inspectPdf(uri: Uri): LoadedDocumentInfo {
        val inspected = inspectSinglePdfFile(uri)
        inspected.coverThumb?.recycle()
        return buildMultiPdfDocument(listOf(inspected.file))
    }

    suspend fun inspectImages(uris: List<Uri>): LoadedDocumentInfo = withContext(Dispatchers.IO) {
        val pages = uris.mapIndexed { idx, uri ->
            val bounds = readImageDimensions(uri)
            val ratio = if (bounds.second > 0) bounds.first.toFloat() / bounds.second.toFloat() else 16f / 9f
            SourcePageItem(
                originalIndex = idx,
                isIncluded = true,
                aspectRatio = ratio,
                sourceFileIndex = 0,
                pageIndexInFile = idx
            )
        }
        val firstBmp = uris.firstOrNull()?.let { decodeSampledImage(it, 160) }
        val isDark = firstBmp?.let {
            val d = detectDarkBackground(it)
            it.recycle()
            d
        } ?: false

        val label = if (uris.size == 1) {
            queryDisplayName(uris.first())?.substringBeforeLast('.') ?: "Photo_Printable"
        } else {
            "Photos_${uris.size}_Slides"
        }

        LoadedDocumentInfo(
            source = SourceDocument.ImageBatch(uris = uris, displayName = label),
            pages = pages,
            isMostlyDarkBoard = isDark
        )
    }

    suspend fun renderRawPageBitmap(
        source: SourceDocument,
        pageItem: SourcePageItem,
        maxDimensionPx: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pageItem.isBlankNote) {
            return@withContext createBlankRuledNoteBitmap(maxDimensionPx, (maxDimensionPx * 0.65f).roundToInt())
        }
        when (source) {
            is SourceDocument.PdfFile -> renderPdfUriPage(source.uri, pageItem.pageIndexInFile, maxDimensionPx)
            is SourceDocument.MultiPdf -> {
                val file = source.files.getOrNull(pageItem.sourceFileIndex) ?: return@withContext null
                renderPdfUriPage(file.uri, pageItem.pageIndexInFile, maxDimensionPx)
            }
            is SourceDocument.ImageBatch -> {
                val uri = source.uris.getOrNull(pageItem.pageIndexInFile) ?: return@withContext null
                decodeSampledImage(uri, maxDimensionPx)
            }
        }
    }

    private suspend fun renderPdfUriPage(uri: Uri, pageIndex: Int, maxDimensionPx: Int): Bitmap? =
        rendererMutex.withLock {
            openPdfRendererLocked(uri)
            val renderer = activeRenderer ?: return@withLock null
            if (pageIndex !in 0 until renderer.pageCount) return@withLock null
            renderer.openPage(pageIndex).use { page ->
                val pw = page.width.coerceAtLeast(1)
                val ph = page.height.coerceAtLeast(1)
                val scale = maxDimensionPx.toFloat() / max(pw, ph).toFloat()
                val targetW = (pw * scale).roundToInt().coerceAtLeast(64)
                val targetH = (ph * scale).roundToInt().coerceAtLeast(64)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }

    suspend fun renderPreviewSheet(
        source: SourceDocument,
        includedPages: List<SourcePageItem>,
        config: PrintConfig,
        sheetIndex: Int,
        showOriginalUnprocessed: Boolean
    ): Pair<Bitmap, Int>? = withContext(Dispatchers.Default) {
        if (includedPages.isEmpty()) return@withContext null
        val perSheet = config.slidesPerSheet
        val totalSheets = config.calculateOutputSheetCount(includedPages.size)
        val clampedSheet = sheetIndex.coerceIn(0, (totalSheets - 1).coerceAtLeast(0))
        val start = clampedSheet * perSheet
        val end = (start + perSheet).coerceAtMost(includedPages.size)
        val slice = includedPages.subList(start, end)

        val previewScale = 1.35f
        val outW = (config.sheetWidthPt() * previewScale).roundToInt()
        val outH = (config.sheetHeightPt() * previewScale).roundToInt()

        val slideMaxDim = when {
            perSheet <= 2 -> 760
            perSheet <= 4 -> 540
            else -> 420
        }

        val bitmaps = mutableListOf<Bitmap>()
        var savedSum = 0

        try {
            for (pageItem in slice) {
                if (pageItem.isBlankNote) {
                    bitmaps.add(createBlankRuledNoteBitmap(slideMaxDim, (slideMaxDim * 0.65f).roundToInt()))
                    continue
                }
                val raw = renderRawPageBitmap(source, pageItem, slideMaxDim) ?: continue
                if (showOriginalUnprocessed) {
                    bitmaps.add(raw)
                } else {
                    val cleaned = ImageCleanProcessor.processBitmap(raw, config)
                    raw.recycle()
                    bitmaps.add(cleaned.bitmap)
                    savedSum += cleaned.inkSavedPercent
                }
            }

            val sheetBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheetBitmap)
            SheetLayoutComposer.renderSheetToCanvas(
                canvas = canvas,
                sheetWidthPx = outW.toFloat(),
                sheetHeightPx = outH.toFloat(),
                slides = bitmaps,
                config = config,
                sheetIndex = clampedSheet,
                totalSheets = totalSheets
            )

            val avgSaved = if (bitmaps.isNotEmpty() && !showOriginalUnprocessed) savedSum / bitmaps.size else 0
            sheetBitmap to avgSaved
        } finally {
            bitmaps.forEach { it.recycle() }
        }
    }

    suspend fun exportPrintablePdf(
        source: SourceDocument,
        includedPages: List<SourcePageItem>,
        config: PrintConfig,
        outputTitle: String,
        onProgress: (currentSheet: Int, totalSheets: Int, message: String) -> Unit
    ): ExportedPdfResult = withContext(Dispatchers.IO) {
        val outDir = File(context.filesDir, "converted_pdfs").apply { mkdirs() }
        val safeName = outputTitle
            .trim()
            .ifBlank { source.displayName }
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "_")
            .take(48)
        val stamp = System.currentTimeMillis()
        val pdfFile = File(outDir, "${safeName}_${stamp}.pdf")
        val thumbFile = File(outDir, "${safeName}_${stamp}_thumb.jpg")

        val perSheet = config.slidesPerSheet
        val totalSheets = config.calculateOutputSheetCount(includedPages.size).coerceAtLeast(1)
        val sheetWpt = config.sheetWidthPt()
        val sheetHpt = config.sheetHeightPt()

        val dpiScale = config.exportDpi.dpi / 72f
        val targetSlideDim = ((max(sheetWpt, sheetHpt) * dpiScale) / when {
            perSheet == 1 -> 1.0f
            perSheet <= 3 -> 1.45f
            perSheet <= 6 -> 1.85f
            else -> 2.3f
        }).roundToInt().coerceIn(520, 1650)

        val pdfDocument = PdfDocument()
        var totalSavedSum = 0
        var processedSlides = 0
        var savedThumb: File? = null

        try {
            for (sheetIdx in 0 until totalSheets) {
                onProgress(sheetIdx + 1, totalSheets, "Building printable sheet ${sheetIdx + 1} of $totalSheets…")
                val start = sheetIdx * perSheet
                val end = (start + perSheet).coerceAtMost(includedPages.size)
                val slice = includedPages.subList(start, end)

                val cleanedSlides = mutableListOf<Bitmap>()
                try {
                    for (item in slice) {
                        if (item.isBlankNote) {
                            cleanedSlides.add(createBlankRuledNoteBitmap(targetSlideDim, (targetSlideDim * 0.65f).roundToInt()))
                            continue
                        }
                        val raw = renderRawPageBitmap(source, item, targetSlideDim) ?: continue
                        val res = withContext(Dispatchers.Default) {
                            ImageCleanProcessor.processBitmap(raw, config)
                        }
                        raw.recycle()
                        cleanedSlides.add(res.bitmap)
                        totalSavedSum += res.inkSavedPercent
                        processedSlides++
                    }

                    val pageInfo = PdfDocument.PageInfo.Builder(sheetWpt, sheetHpt, sheetIdx + 1).create()
                    val pdfPage = pdfDocument.startPage(pageInfo)
                    SheetLayoutComposer.renderSheetToCanvas(
                        canvas = pdfPage.canvas,
                        sheetWidthPx = sheetWpt.toFloat(),
                        sheetHeightPx = sheetHpt.toFloat(),
                        slides = cleanedSlides,
                        config = config,
                        sheetIndex = sheetIdx,
                        totalSheets = totalSheets
                    )
                    pdfDocument.finishPage(pdfPage)

                    if (sheetIdx == 0) {
                        val thumbW = 300
                        val thumbH = (300f * sheetHpt / sheetWpt).roundToInt()
                        val thumbBmp = Bitmap.createBitmap(thumbW, thumbH, Bitmap.Config.ARGB_8888)
                        val tCanvas = Canvas(thumbBmp)
                        SheetLayoutComposer.renderSheetToCanvas(
                            canvas = tCanvas,
                            sheetWidthPx = thumbW.toFloat(),
                            sheetHeightPx = thumbH.toFloat(),
                            slides = cleanedSlides,
                            config = config,
                            sheetIndex = 0,
                            totalSheets = totalSheets
                        )
                        FileOutputStream(thumbFile).use { fos ->
                            thumbBmp.compress(Bitmap.CompressFormat.JPEG, 86, fos)
                        }
                        thumbBmp.recycle()
                        savedThumb = thumbFile
                    }
                } finally {
                    cleanedSlides.forEach { it.recycle() }
                }
            }

            onProgress(totalSheets, totalSheets, "Saving printable PDF…")
            FileOutputStream(pdfFile).use { fos ->
                pdfDocument.writeTo(fos)
            }
        } finally {
            pdfDocument.close()
        }

        val avgSaved = if (processedSlides > 0) totalSavedSum / processedSlides else 0
        val paperSaved = config.calculatePaperSavedPercent(includedPages.size)

        ExportedPdfResult(
            title = safeName,
            pdfFile = pdfFile,
            thumbnailFile = savedThumb,
            sourcePageCount = includedPages.size,
            outputSheetCount = totalSheets,
            fileSizeBytes = pdfFile.length(),
            paperSavedPercent = paperSaved,
            inkSavedPercent = avgSaved
        )
    }

    suspend fun renderSavedPdfPage(file: File, pageIndex: Int, maxDimPx: Int = 1400): Pair<Bitmap, Int>? =
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext null
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val total = renderer.pageCount
                    if (total <= 0) return@withContext null
                    val idx = pageIndex.coerceIn(0, total - 1)
                    renderer.openPage(idx).use { page ->
                        val pw = page.width.coerceAtLeast(1)
                        val ph = page.height.coerceAtLeast(1)
                        val scale = maxDimPx.toFloat() / max(pw, ph).toFloat()
                        val w = (pw * scale).roundToInt().coerceAtLeast(100)
                        val h = (ph * scale).roundToInt().coerceAtLeast(100)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp to total
                    }
                }
            }
        }

    fun closeActivePdf() {
        runCatching { activeRenderer?.close() }
        runCatching { activePfd?.close() }
        activeRenderer = null
        activePfd = null
        activePdfUri = null
    }

    private fun openPdfRendererLocked(uri: Uri) {
        if (activePdfUri == uri && activeRenderer != null) return
        closeActivePdf()
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("Could not open file descriptor for URI")
        activePfd = pfd
        activeRenderer = PdfRenderer(pfd)
        activePdfUri = uri
    }

    private fun detectDarkBackground(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        var darkCount = 0
        val step = max(1, pixels.size / 1000)
        var sampled = 0
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            if (lum < 110f) darkCount++
            sampled++
            i += step
        }
        return sampled > 0 && (darkCount.toFloat() / sampled.toFloat()) > 0.52f
    }

    private fun readImageDimensions(uri: Uri): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
        return opts.outWidth.coerceAtLeast(1) to opts.outHeight.coerceAtLeast(1)
    }

    private fun decodeSampledImage(uri: Uri, maxDim: Int): Bitmap? {
        val (origW, origH) = readImageDimensions(uri)
        var inSampleSize = 1
        while (max(origW / inSampleSize, origH / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return null

        val curMax = max(decoded.width, decoded.height)
        if (curMax <= maxDim) return decoded

        val ratio = maxDim.toFloat() / curMax.toFloat()
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * ratio).roundToInt().coerceAtLeast(32),
            (decoded.height * ratio).roundToInt().coerceAtLeast(32),
            true
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun createBlankRuledNoteBitmap(width: Int, height: Int): Bitmap {
        val w = width.coerceAtLeast(160)
        val h = height.coerceAtLeast(110)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = (h * 0.075f).coerceIn(12f, 24f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val pad = w * 0.06f
        c.drawText("EXTRA NOTES", pad, pad + headerPaint.textSize, headerPaint)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = (h / 260f).coerceAtLeast(1f)
        }
        var y = pad + headerPaint.textSize + h * 0.08f
        val step = (h * 0.11f).coerceAtLeast(14f)
        while (y < h - pad) {
            c.drawLine(pad, y, w - pad, y, linePaint)
            y += step
        }
        return bmp
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }
}

/**
 * Direct system printing, FileProvider sharing, and SAF Copy-to-Device helpers.
 */
object PdfActionHelper {

    fun printPdfFile(context: Context, file: File, jobTitle: String) {
        if (!file.exists()) return
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobTitle.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print("SmartPrintable_$jobTitle", adapter, PrintAttributes.Builder().build())
    }

    fun sharePdfFile(context: Context, file: File, title: String) {
        if (!file.exists()) return
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "$title.pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Printable PDF"))
        }
    }

    fun sharePdfToWhatsApp(context: Context, file: File, title: String) {
        if (!file.exists()) return
        val contentUri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull() ?: return

        val whatsappPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in whatsappPackages) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                setPackage(pkg)
                putExtra(Intent.EXTRA_STREAM, contentUri)
                putExtra(Intent.EXTRA_SUBJECT, "$title.pdf")
                putExtra(Intent.EXTRA_TEXT, "$title.pdf — Created with Smart Printable")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (intent.resolveActivity(context.packageManager) != null) {
                val launched = runCatching { context.startActivity(intent) }.isSuccess
                if (launched) return
            }
        }
        // Fallback cleanly to system share sheet if WhatsApp is not installed
        sharePdfFile(context, file, title)
    }

    suspend fun copyFileToSafUri(context: Context, sourceFile: File, targetUri: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(targetUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                } != null
            }.getOrDefault(false)
        }
}
