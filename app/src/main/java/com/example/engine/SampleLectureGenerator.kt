package com.example.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates a realistic 8-page dark smart-board lecture PDF on-device so users can
 * immediately test Smart-Board Background Removal, Multi-Slide Grids, Quick Notes,
 * and Page Exclusion without needing to hunt for a PDF first.
 */
object SampleLectureGenerator {

    suspend fun getOrCreateSampleLectureUri(context: Context): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "sample_pdfs").apply { mkdirs() }
        val file = File(dir, "Physics_Lecture_04_Kinematics_DarkBoard.pdf")
        if (!file.exists() || file.length() < 1024L) {
            generateSamplePdf(file)
        }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun generateSamplePdf(outputFile: File) {
        val doc = PdfDocument()
        val slideW = 960
        val slideH = 540 // 16:9 smart-board aspect ratio

        val slides = listOf(
            SlideSpec(
                tag = "INTRO · SKIP FOR PRINT",
                title = "Live Batch — Physics Lecture 04",
                subtitle = "Welcome! Audio check & class schedule (Tap in Pages tab to exclude)",
                bullets = listOf(
                    "• Today's Topic: Projectile Motion & Wave Equations",
                    "• DPP #04 solutions available after class",
                    "• Tip: Use Smart Printable's Pages tab to remove this intro slide!"
                ),
                bgColor = Color.rgb(16, 20, 30),
                accentColor = Color.rgb(251, 146, 60),
                diagramType = DiagramType.BANNER
            ),
            SlideSpec(
                tag = "SLIDE 01 · KINEMATICS",
                title = "Equations of Uniformly Accelerated Motion",
                subtitle = "Derived from velocity-time graph area & slope",
                bullets = listOf(
                    "1)  v  =  u + a·t",
                    "2)  s  =  u·t + ½·a·t²",
                    "3)  v² =  u² + 2·a·s",
                    "4)  Sₙ =  u + (a/2)·(2n − 1)   [nth second displacement]"
                ),
                bgColor = Color.rgb(14, 18, 26),
                accentColor = Color.rgb(56, 189, 248),
                diagramType = DiagramType.VELOCITY_GRAPH
            ),
            SlideSpec(
                tag = "SLIDE 02 · PROJECTILE MOTION",
                title = "Oblique Projectile Trajectory & Range",
                subtitle = "Initial velocity u at angle θ with horizontal",
                bullets = listOf(
                    "• Horizontal:  uₓ = u·cos(θ),   aₓ = 0",
                    "• Vertical:    uᵧ = u·sin(θ),   aᵧ = −g",
                    "• Time of Flight:  T = (2·u·sin θ) / g",
                    "• Max Height:      H = (u²·sin²θ) / 2g",
                    "• Horizontal Range: R = (u²·sin 2θ) / g   (Max at θ = 45°)"
                ),
                bgColor = Color.rgb(12, 22, 28),
                accentColor = Color.rgb(45, 212, 191),
                diagramType = DiagramType.PARABOLA
            ),
            SlideSpec(
                tag = "SLIDE 03 · SOLVED NUMERICAL",
                title = "Problem: Ball Thrown at 30° from Ground",
                subtitle = "Given u = 40 m/s, θ = 30°, g = 10 m/s²",
                bullets = listOf(
                    "• uₓ = 40·cos(30°) = 20√3 m/s",
                    "• uᵧ = 40·sin(30°) = 20 m/s",
                    "• T = 2(20)/10 = 4.0 seconds",
                    "• Hₘₐₓ = 20² / (2·10) = 20 meters",
                    "• Range R = 20√3 × 4 = 80√3 ≈ 138.6 m"
                ),
                bgColor = Color.rgb(18, 22, 32),
                accentColor = Color.rgb(250, 204, 21),
                diagramType = DiagramType.VECTOR_TRIANGLE
            ),
            SlideSpec(
                tag = "SLIDE 04 · SIMPLE HARMONIC MOTION",
                title = "Sinusoidal Wave & Phase Relation",
                subtitle = "Displacement x(t) = A·sin(ωt + φ)",
                bullets = listOf(
                    "• Velocity:      v = ω·√(A² − x²)",
                    "• Acceleration:  a = −ω²·x   (Restoring force F = −k·x)",
                    "• Time Period:   T = 2π·√(m / k) = 2π·√(L / g)",
                    "• Total Energy:  E = ½·k·A²  (Conserved)"
                ),
                bgColor = Color.rgb(14, 26, 22),
                accentColor = Color.rgb(74, 222, 128),
                diagramType = DiagramType.SINE_WAVE
            ),
            SlideSpec(
                tag = "SLIDE 05 · NEWTON'S LAWS",
                title = "Free Body Diagram — Inclined Plane",
                subtitle = "Block of mass m on frictionless slope θ",
                bullets = listOf(
                    "• Normal Reaction:   N = m·g·cos(θ)",
                    "• Driving Component: F∥ = m·g·sin(θ)",
                    "• Acceleration:      a = g·sin(θ)",
                    "• With friction μ:   a = g·(sin θ − μ·cos θ)"
                ),
                bgColor = Color.rgb(22, 18, 28),
                accentColor = Color.rgb(244, 114, 182),
                diagramType = DiagramType.INCLINE
            ),
            SlideSpec(
                tag = "SLIDE 06 · ELECTRIC CIRCUITS",
                title = "Ohm's Law & Series-Parallel Equivalent",
                subtitle = "DC network analysis fundamentals",
                bullets = listOf(
                    "• Ohm's Law:     V = I · R   |   Power P = I²R = V²/R",
                    "• Series:        Rₑq = R₁ + R₂ + R₃",
                    "• Parallel:      1/Rₑq = 1/R₁ + 1/R₂ + 1/R₃",
                    "• Kirchhoff KVL: Σ ΔV = 0 around any closed loop"
                ),
                bgColor = Color.rgb(15, 21, 34),
                accentColor = Color.rgb(129, 140, 248),
                diagramType = DiagramType.CIRCUIT
            ),
            SlideSpec(
                tag = "SLIDE 07 · QUICK REVISION",
                title = "Exam Formula Sheet Summary",
                subtitle = "High-yield constants & SI units to memorize",
                bullets = listOf(
                    "• g = 9.81 m/s²   |   G = 6.67 × 10⁻¹¹ N·m²/kg²",
                    "• c = 3.0 × 10⁸ m/s   |   h = 6.626 × 10⁻³⁴ J·s",
                    "• 1 eV = 1.6 × 10⁻¹⁹ J   |   R = 8.314 J/(mol·K)",
                    "• Try Deep Clean + 6 Slides / Quick Note for crisp A4 notes!"
                ),
                bgColor = Color.rgb(16, 19, 27),
                accentColor = Color.rgb(52, 211, 153),
                diagramType = DiagramType.FORMULA_CARD
            )
        )

        slides.forEachIndexed { idx, spec ->
            val pageInfo = PdfDocument.PageInfo.Builder(slideW, slideH, idx + 1).create()
            val page = doc.startPage(pageInfo)
            drawSmartBoardSlide(page.canvas, slideW.toFloat(), slideH.toFloat(), spec, idx + 1, slides.size)
            doc.finishPage(page)
        }

        FileOutputStream(outputFile).use { fos ->
            doc.writeTo(fos)
        }
        doc.close()
    }

    private fun drawSmartBoardSlide(
        canvas: Canvas,
        w: Float,
        h: Float,
        spec: SlideSpec,
        pageNum: Int,
        total: Int
    ) {
        // Dark smart-board background
        canvas.drawColor(spec.bgColor)

        // Subtle dark grid lines like real smart-boards
        val gridPaint = Paint().apply {
            color = Color.argb(26, 255, 255, 255)
            strokeWidth = 1f
        }
        var gx = 40f
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += 40f
        }
        var gy = 40f
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += 40f
        }

        // Top accent bar
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = spec.accentColor }
        canvas.drawRect(0f, 0f, w, 7f, accentPaint)

        // Tag pill
        val tagBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, Color.red(spec.accentColor), Color.green(spec.accentColor), Color.blue(spec.accentColor))
        }
        canvas.drawRoundRect(RectF(42f, 28f, 340f, 60f), 8f, 8f, tagBg)

        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = spec.accentColor
            textSize = 16f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(spec.tag, 56f, 50f, tagPaint)

        // Title
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(245, 248, 255)
            textSize = 31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(spec.title, 42f, 108f, titlePaint)

        // Subtitle
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(175, 190, 212)
            textSize = 18f
        }
        canvas.drawText(spec.subtitle, 42f, 140f, subPaint)

        // Divider
        val divPaint = Paint().apply {
            color = Color.argb(70, 255, 255, 255)
            strokeWidth = 1.5f
        }
        canvas.drawLine(42f, 158f, w - 42f, 158f, divPaint)

        // Chalk bullets on left side
        val bulletPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(236, 242, 252)
            textSize = 21f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        var y = 210f
        spec.bullets.forEach { line ->
            canvas.drawText(line, 46f, y, bulletPaint)
            y += 48f
        }

        // Right-side diagram box
        val diagRect = RectF(w * 0.62f, 184f, w - 42f, h - 56f)
        val diagBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, Color.red(spec.accentColor), Color.green(spec.accentColor), Color.blue(spec.accentColor))
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(diagRect, 14f, 14f, diagBorder)
        drawDiagram(canvas, diagRect, spec.diagramType, spec.accentColor)

        // Slide footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(140, 152, 175)
            textSize = 14f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("SmartBoard Lecture · Slide $pageNum / $total", w - 42f, h - 20f, footerPaint)
    }

    private fun drawDiagram(canvas: Canvas, rect: RectF, type: DiagramType, accent: Int) {
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(210, 222, 240)
            strokeWidth = 2.5f
            style = Paint.Style.STROKE
        }
        val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            strokeWidth = 4f
            style = Paint.Style.STROKE
        }
        val yellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 204, 21)
            strokeWidth = 3f
            style = Paint.Style.STROKE
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 240, 255)
            textSize = 16f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val pad = 28f
        val left = rect.left + pad
        val right = rect.right - pad
        val top = rect.top + pad
        val bottom = rect.bottom - pad

        when (type) {
            DiagramType.VELOCITY_GRAPH -> {
                canvas.drawLine(left, bottom, right, bottom, axisPaint)
                canvas.drawLine(left, bottom, left, top, axisPaint)
                canvas.drawLine(left, bottom - 40f, right - 20f, top + 20f, curvePaint)
                canvas.drawText("v (m/s)", left + 8f, top + 14f, labelPaint)
                canvas.drawText("t (s)", right - 44f, bottom - 10f, labelPaint)
                canvas.drawText("Slope = a", rect.centerX() - 36f, rect.centerY(), labelPaint)
            }
            DiagramType.PARABOLA -> {
                canvas.drawLine(left, bottom, right, bottom, axisPaint)
                canvas.drawLine(left, bottom, left, top, axisPaint)
                val path = Path().apply {
                    moveTo(left, bottom)
                    quadTo((left + right) * 0.5f, top - 30f, right - 12f, bottom)
                }
                canvas.drawPath(path, curvePaint)
                canvas.drawLine((left + right) * 0.5f, bottom, (left + right) * 0.5f, top + 58f, yellowPaint)
                canvas.drawText("H max", (left + right) * 0.5f + 8f, rect.centerY(), labelPaint)
                canvas.drawText("Range R", (left + right) * 0.42f, bottom - 8f, labelPaint)
            }
            DiagramType.SINE_WAVE -> {
                val midY = (top + bottom) * 0.5f
                canvas.drawLine(left, midY, right, midY, axisPaint)
                canvas.drawLine(left, top, left, bottom, axisPaint)
                val path = Path()
                val steps = 80
                val amp = (bottom - top) * 0.36f
                for (i in 0..steps) {
                    val t = i.toFloat() / steps
                    val x = left + t * (right - left)
                    val y = midY - (sin(t * 4.0 * PI) * amp).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, curvePaint)
                canvas.drawText("+A", left + 8f, top + 20f, labelPaint)
                canvas.drawText("−A", left + 8f, bottom - 8f, labelPaint)
            }
            DiagramType.INCLINE -> {
                val tri = Path().apply {
                    moveTo(left, bottom)
                    lineTo(right, bottom)
                    lineTo(right, top + 30f)
                    close()
                }
                canvas.drawPath(tri, axisPaint)
                canvas.drawRect(rect.centerX() - 22f, rect.centerY() - 22f, rect.centerX() + 22f, rect.centerY() + 22f, curvePaint)
                canvas.drawText("θ", left + 36f, bottom - 12f, labelPaint)
                canvas.drawText("m·g·sinθ", rect.centerX() - 48f, top + 32f, labelPaint)
            }
            DiagramType.CIRCUIT -> {
                canvas.drawRect(left + 20f, top + 24f, right - 20f, bottom - 24f, axisPaint)
                canvas.drawRect(rect.centerX() - 36f, top + 12f, rect.centerX() + 36f, top + 36f, curvePaint)
                canvas.drawText("R = 10 Ω", rect.centerX() - 34f, top + 64f, labelPaint)
                canvas.drawText("V = 12 V", rect.centerX() - 34f, bottom - 36f, labelPaint)
            }
            DiagramType.VECTOR_TRIANGLE -> {
                canvas.drawLine(left, bottom, right - 10f, bottom, axisPaint)
                canvas.drawLine(left, bottom, right - 10f, top + 20f, curvePaint)
                canvas.drawLine(right - 10f, bottom, right - 10f, top + 20f, yellowPaint)
                canvas.drawText("u = 40", rect.centerX() - 56f, rect.centerY() - 10f, labelPaint)
                canvas.drawText("uₓ = 20√3", rect.centerX() - 34f, bottom - 10f, labelPaint)
            }
            DiagramType.BANNER, DiagramType.FORMULA_CARD -> {
                canvas.drawCircle(rect.centerX(), rect.centerY() - 10f, 52f, curvePaint)
                canvas.drawCircle(rect.centerX(), rect.centerY() - 10f, 32f, yellowPaint)
                canvas.drawText("A4 READY", rect.centerX() - 42f, bottom - 10f, labelPaint)
            }
        }
    }

    private enum class DiagramType {
        BANNER, VELOCITY_GRAPH, PARABOLA, VECTOR_TRIANGLE, SINE_WAVE, INCLINE, CIRCUIT, FORMULA_CARD
    }

    private data class SlideSpec(
        val tag: String,
        val title: String,
        val subtitle: String,
        val bullets: List<String>,
        val bgColor: Int,
        val accentColor: Int,
        val diagramType: DiagramType
    )
}
