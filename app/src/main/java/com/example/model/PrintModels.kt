package com.example.model

import android.net.Uri
import kotlin.math.ceil

enum class LayoutCategory(val label: String) {
    MULTI_SLIDE("Multi-Slide"),
    QUICK_NOTE("Quick Note"),
    A4_BOOK("A4 & Book"),
    CUSTOM("Custom")
}

enum class LayoutPreset(
    val title: String,
    val subtitle: String,
    val badge: String?,
    val category: LayoutCategory,
    val defaultRows: Int,
    val defaultCols: Int,
    val defaultOrientation: PageOrientation,
    val isQuickNote: Boolean = false
) {
    // Standard Multi-Slide Grids
    SLIDES_6("6 Slides", "3×2 · Balanced & clear", "RECOMMENDED", LayoutCategory.MULTI_SLIDE, 3, 2, PageOrientation.LANDSCAPE),
    SLIDES_4("4 Slides", "2×2 · Best readability", "BEST READING", LayoutCategory.MULTI_SLIDE, 2, 2, PageOrientation.LANDSCAPE),
    SLIDES_8("8 Slides", "4×2 · Huge backlog saver", "BACKLOG SAVER", LayoutCategory.MULTI_SLIDE, 4, 2, PageOrientation.PORTRAIT),
    SLIDES_3("3 Slides", "3×1 · Tall clear slides", "POPULAR", LayoutCategory.MULTI_SLIDE, 3, 1, PageOrientation.PORTRAIT),
    SLIDES_2("2 Slides", "2×1 · Large formulas", null, LayoutCategory.MULTI_SLIDE, 2, 1, PageOrientation.PORTRAIT),
    SLIDES_1("1 Slide", "Full page landscape", null, LayoutCategory.MULTI_SLIDE, 1, 1, PageOrientation.LANDSCAPE),
    SLIDES_10("10 Slides", "5×2 · Compact revision", "COMPACT", LayoutCategory.MULTI_SLIDE, 5, 2, PageOrientation.PORTRAIT),
    SLIDES_12("12 Slides", "4×3 · Exam cram grid", "MAX SAVE", LayoutCategory.MULTI_SLIDE, 4, 3, PageOrientation.LANDSCAPE),

    // Quick Note Templates (slides + lined writing area)
    QUICK_NOTE_3_SIDE(
        "3 + Side Notes",
        "Writing space beside each slide",
        "STUDY NOTE",
        LayoutCategory.QUICK_NOTE,
        3,
        1,
        PageOrientation.PORTRAIT,
        isQuickNote = true
    ),
    QUICK_NOTE_4_RIGHT(
        "4 + Note Column",
        "4 slides + right note box",
        "QUICK NOTE",
        LayoutCategory.QUICK_NOTE,
        4,
        1,
        PageOrientation.PORTRAIT,
        isQuickNote = true
    ),
    QUICK_NOTE_6_BOTTOM(
        "6 + Bottom Notes",
        "6 slides + key formula box",
        "REVISION",
        LayoutCategory.QUICK_NOTE,
        3,
        2,
        PageOrientation.PORTRAIT,
        isQuickNote = true
    ),

    // A4 Notes & Book Formats
    BOOK_1_A4("A4 Full Page", "1 portrait page / sheet", null, LayoutCategory.A4_BOOK, 1, 1, PageOrientation.PORTRAIT),
    BOOK_2_SPREAD("Book Spread", "2 pages side-by-side", "BOOKLET", LayoutCategory.A4_BOOK, 1, 2, PageOrientation.LANDSCAPE),
    BOOK_4_SHEET("4-Up Notes", "4 portrait pages / A4", null, LayoutCategory.A4_BOOK, 2, 2, PageOrientation.PORTRAIT),

    // Custom Builder (up to 30 slides/sheet)
    CUSTOM("Custom Grid", "Choose rows × columns", "CUSTOM", LayoutCategory.CUSTOM, 3, 2, PageOrientation.PORTRAIT);

    val slidesPerSheet: Int
        get() = when (this) {
            QUICK_NOTE_3_SIDE -> 3
            QUICK_NOTE_4_RIGHT -> 4
            QUICK_NOTE_6_BOTTOM -> 6
            else -> defaultRows * defaultCols
        }
}

enum class CleanMode(val title: String, val subtitle: String) {
    ORIGINAL("Original", "Keep slides as-is"),
    NORMAL_CLEAN("Standard Clean", "Convert dark board to white"),
    DEEP_CLEAN("Deep Clean", "Pure white page, sharp diagrams")
}

enum class ColorMode(val title: String, val subtitle: String) {
    BLACK_AND_WHITE("B&W Print", "Crisp, economical & clear · Recommended"),
    COLOR("Colour Print", "Keep colored diagrams & highlights")
}

enum class PageOrientation(val title: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PaperSize(val title: String, val widthPt: Int, val heightPt: Int, val labelDim: String) {
    A4("A4", 595, 842, "210 × 297 mm"),
    LETTER("Letter", 612, 792, "8.5 × 11 in"),
    LEGAL("Legal", 612, 1008, "8.5 × 14 in")
}

enum class ReadingOrder(val title: String) {
    ROW_FIRST("Left → Right"),
    COLUMN_FIRST("Top → Bottom")
}

enum class NoteLineStyle(val title: String) {
    RULED("Ruled"),
    DOTTED("Dotted"),
    GRID("Grid"),
    BLANK("Blank")
}

enum class ExportDpi(val label: String, val dpi: Int, val subtitle: String) {
    ECO_150("Fast · 150 DPI", 150, "Small file, quick print"),
    STANDARD_200("Clear · 200 DPI", 200, "Sharp notes · Recommended"),
    HD_300("Ultra HD · 300 DPI", 300, "Best for tiny formulas")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class PrintConfig(
    val preset: LayoutPreset = LayoutPreset.SLIDES_6,
    val customRows: Int = 3,
    val customCols: Int = 2,
    val orientation: PageOrientation = PageOrientation.LANDSCAPE,
    val paperSize: PaperSize = PaperSize.A4,
    val readingOrder: ReadingOrder = ReadingOrder.ROW_FIRST,
    val cleanMode: CleanMode = CleanMode.DEEP_CLEAN,
    val colorMode: ColorMode = ColorMode.BLACK_AND_WHITE,
    val whiteThreshold: Float = 0.78f,
    val contrastBoost: Float = 1.18f,
    val brightnessShift: Float = 0.0f,
    val showBorders: Boolean = true,
    val showPageNumbers: Boolean = true,
    val showDateStamp: Boolean = true,
    val headerTitle: String = "",
    val outerMarginPt: Float = 12f,
    val slideGapPt: Float = 5f,
    val noteLineStyle: NoteLineStyle = NoteLineStyle.RULED,
    val exportDpi: ExportDpi = ExportDpi.STANDARD_200
) {
    val effectiveRows: Int
        get() = if (preset == LayoutPreset.CUSTOM) customRows.coerceIn(1, 6) else preset.defaultRows

    val effectiveCols: Int
        get() = if (preset == LayoutPreset.CUSTOM) customCols.coerceIn(1, 5) else preset.defaultCols

    val slidesPerSheet: Int
        get() = if (preset == LayoutPreset.CUSTOM) effectiveRows * effectiveCols else preset.slidesPerSheet

    fun sheetWidthPt(): Int =
        if (orientation == PageOrientation.PORTRAIT) paperSize.widthPt else paperSize.heightPt

    fun sheetHeightPt(): Int =
        if (orientation == PageOrientation.PORTRAIT) paperSize.heightPt else paperSize.widthPt

    fun calculateOutputSheetCount(includedPageCount: Int): Int {
        if (includedPageCount <= 0) return 0
        return ceil(includedPageCount.toDouble() / slidesPerSheet.toDouble()).toInt()
    }

    fun calculatePaperSavedPercent(includedPageCount: Int): Int {
        if (includedPageCount <= 1) return 0
        val sheets = calculateOutputSheetCount(includedPageCount)
        return (((includedPageCount - sheets).toFloat() / includedPageCount.toFloat()) * 100f)
            .toInt()
            .coerceIn(0, 96)
    }
}

data class PdfSourceFile(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val pageCount: Int,
    val isPortraitDocument: Boolean = false,
    val isMostlyDarkBoard: Boolean = false,
    val pageAspectRatios: List<Float> = emptyList()
)

data class SourcePageItem(
    val originalIndex: Int,
    val isIncluded: Boolean = true,
    val aspectRatio: Float = 16f / 9f,
    val isBlankNote: Boolean = false,
    val sourceFileIndex: Int = 0,
    val pageIndexInFile: Int = originalIndex,
    val sourceFileLabel: String = ""
)

sealed class SourceDocument {
    abstract val displayName: String
    abstract val pageCount: Int

    data class PdfFile(
        val uri: Uri,
        override val displayName: String,
        override val pageCount: Int,
        val isPortraitDocument: Boolean = false
    ) : SourceDocument()

    data class MultiPdf(
        val files: List<PdfSourceFile>,
        override val displayName: String
    ) : SourceDocument() {
        override val pageCount: Int get() = files.sumOf { it.pageCount }
    }

    data class ImageBatch(
        val uris: List<Uri>,
        override val displayName: String
    ) : SourceDocument() {
        override val pageCount: Int get() = uris.size
    }
}
