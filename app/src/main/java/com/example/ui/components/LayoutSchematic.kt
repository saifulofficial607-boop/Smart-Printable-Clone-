package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ConvertedPdfEntity
import com.example.model.LayoutPreset
import com.example.model.PageOrientation
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Draws a crisp live schematic preview of any A4 layout preset (slides grid + quick note columns).
 */
@Composable
fun LayoutSchematicPreview(
    preset: LayoutPreset,
    modifier: Modifier = Modifier,
    customRows: Int = preset.defaultRows,
    customCols: Int = preset.defaultCols,
    orientation: PageOrientation = preset.defaultOrientation,
    isSelected: Boolean = false
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val slideFill = if (isSelected) primaryColor.copy(alpha = 0.22f) else primaryColor.copy(alpha = 0.12f)
    val slideStroke = if (isSelected) primaryColor else primaryColor.copy(alpha = 0.55f)
    val noteFill = secondaryColor.copy(alpha = 0.14f)
    val noteLine = secondaryColor.copy(alpha = 0.65f)
    val paperBg = Color.White
    val paperOutline = if (isSelected) primaryColor else MaterialTheme.colorScheme.outline

    val sheetRatio = if (orientation == PageOrientation.PORTRAIT) 0.72f else 1.38f

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .aspectRatio(sheetRatio, matchHeightConstraintsFirst = orientation == PageOrientation.PORTRAIT)
                .fillMaxSize()
        ) {
            val w = size.width
            val h = size.height
            val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            drawRoundRect(color = paperBg, cornerRadius = corner)
            drawRoundRect(
                color = paperOutline,
                cornerRadius = corner,
                style = Stroke(width = if (isSelected) 1.6.dp.toPx() else 1.dp.toPx())
            )

            val pad = w.coerceAtMost(h) * 0.10f
            val gap = w.coerceAtMost(h) * 0.06f
            val innerW = w - pad * 2f
            val innerH = h - pad * 2f

            fun drawSlideBox(x: Float, y: Float, bw: Float, bh: Float) {
                val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                drawRoundRect(color = slideFill, topLeft = Offset(x, y), size = Size(bw, bh), cornerRadius = r)
                drawRoundRect(
                    color = slideStroke,
                    topLeft = Offset(x, y),
                    size = Size(bw, bh),
                    cornerRadius = r,
                    style = Stroke(width = 0.8.dp.toPx())
                )
            }

            fun drawNoteArea(x: Float, y: Float, bw: Float, bh: Float, lines: Int) {
                val r = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                drawRoundRect(color = noteFill, topLeft = Offset(x, y), size = Size(bw, bh), cornerRadius = r)
                val step = bh / (lines + 1).toFloat()
                for (i in 1..lines) {
                    val ly = y + step * i
                    drawLine(
                        color = noteLine,
                        start = Offset(x + bw * 0.12f, ly),
                        end = Offset(x + bw * 0.88f, ly),
                        strokeWidth = 0.9.dp.toPx()
                    )
                }
            }

            when (preset) {
                LayoutPreset.QUICK_NOTE_3_SIDE -> {
                    val rows = 3
                    val rowH = (innerH - gap * (rows - 1)) / rows
                    val slideW = (innerW - gap) * 0.56f
                    val noteW = innerW - slideW - gap
                    for (r in 0 until rows) {
                        val y = pad + r * (rowH + gap)
                        drawSlideBox(pad, y, slideW, rowH)
                        drawNoteArea(pad + slideW + gap, y, noteW, rowH, lines = 3)
                    }
                }

                LayoutPreset.QUICK_NOTE_4_RIGHT -> {
                    val slideAreaW = (innerW - gap) * 0.60f
                    val noteW = innerW - slideAreaW - gap
                    val rows = 4
                    val rowH = (innerH - gap * (rows - 1)) / rows
                    for (r in 0 until rows) {
                        drawSlideBox(pad, pad + r * (rowH + gap), slideAreaW, rowH)
                    }
                    drawNoteArea(pad + slideAreaW + gap, pad, noteW, innerH, lines = 7)
                }

                LayoutPreset.QUICK_NOTE_6_BOTTOM -> {
                    val topH = (innerH - gap) * 0.72f
                    val botH = innerH - topH - gap
                    val rows = 3
                    val cols = 2
                    val cellW = (innerW - gap) / cols
                    val cellH = (topH - gap * (rows - 1)) / rows
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            drawSlideBox(pad + c * (cellW + gap), pad + r * (cellH + gap), cellW, cellH)
                        }
                    }
                    drawNoteArea(pad, pad + topH + gap, innerW, botH, lines = 3)
                }

                else -> {
                    val rows = if (preset == LayoutPreset.CUSTOM) customRows.coerceIn(1, 6) else preset.defaultRows
                    val cols = if (preset == LayoutPreset.CUSTOM) customCols.coerceIn(1, 5) else preset.defaultCols
                    val cellW = (innerW - gap * (cols - 1)) / cols
                    val cellH = (innerH - gap * (rows - 1)) / rows
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            drawSlideBox(
                                pad + c * (cellW + gap),
                                pad + r * (cellH + gap),
                                cellW,
                                cellH
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConvertedPdfCard(
    entity: ConvertedPdfEntity,
    onOpen: () -> Unit,
    onPrint: () -> Unit,
    onShare: () -> Unit,
    onSaveCopy: () -> Unit,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val thumbBitmap = remember(entity.thumbnailPath) {
        entity.thumbnailPath?.let { path ->
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
        }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("converted_pdf_card_${entity.id}")
            .clickable(onClick = onOpen),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Miniature Sheet 1 Thumbnail
            Surface(
                modifier = Modifier
                    .width(56.dp)
                    .height(74.dp),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap,
                        contentDescription = "Preview of ${entity.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = "PDF thumbnail",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entity.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${entity.sourcePageCount} slides → ${entity.outputSheetCount} sheets · ${formatFileSize(entity.fileSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallMetricPill(
                        text = entity.layoutLabel,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (entity.paperSavedPercent > 0) {
                        SmallMetricPill(
                            text = "${entity.paperSavedPercent}% less paper",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${entity.colorModeLabel} · ${formatShortDate(entity.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Direct Print quick button + More menu
            Column(horizontalAlignment = Alignment.End) {
                IconButton(
                    onClick = onPrint,
                    modifier = Modifier.testTag("print_card_btn_${entity.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Print,
                        contentDescription = "Print ${entity.title}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "More actions for ${entity.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Share PDF") },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Save Copy to Device") },
                            leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onSaveCopy()
                            }
                        )
                        if (onRename != null) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                }
                            )
                        }
                        if (onDelete != null) {
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmallMetricPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1
        )
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}

fun formatShortDate(epochMs: Long): String {
    return SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(epochMs))
}
