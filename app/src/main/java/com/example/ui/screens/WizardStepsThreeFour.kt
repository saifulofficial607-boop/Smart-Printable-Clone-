package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.model.CleanMode
import com.example.model.ColorMode
import com.example.model.LayoutCategory
import com.example.model.LayoutPreset
import com.example.model.PageOrientation
import com.example.model.PrintConfig
import com.example.model.ReadingOrder
import com.example.ui.components.LayoutSchematicPreview
import com.example.ui.components.SmallMetricPill
import com.example.viewmodel.StudioUiState
import kotlin.math.roundToInt

@Composable
fun StepChooseLayoutContent(
    state: StudioUiState,
    onSelectPreset: (LayoutPreset) -> Unit,
    onUpdateConfig: ((PrintConfig) -> PrintConfig) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCustomMode by remember(state.config.preset) {
        mutableStateOf(state.config.preset == LayoutPreset.CUSTOM)
    }
    var categoryFilter by remember { mutableStateOf<LayoutCategory?>(null) }

    val presetList = remember(categoryFilter) {
        LayoutPreset.entries
            .filter { it != LayoutPreset.CUSTOM }
            .filter { categoryFilter == null || it.category == categoryFilter }
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "How many slides per A4 sheet?",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "More slides per sheet = fewer pages to print and faster backlog revision.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Segmented Toggle: Preset Layouts (Recommended) vs Custom Grid
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            onClick = {
                                showCustomMode = false
                                if (state.config.preset == LayoutPreset.CUSTOM) {
                                    onSelectPreset(LayoutPreset.SLIDES_6)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (!showCustomMode) MaterialTheme.colorScheme.surface else Color.Transparent,
                            shadowElevation = if (!showCustomMode) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("layout_mode_presets")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Preset Layouts",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (!showCustomMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Recommended",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                showCustomMode = true
                                onSelectPreset(LayoutPreset.CUSTOM)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (showCustomMode) MaterialTheme.colorScheme.surface else Color.Transparent,
                            shadowElevation = if (showCustomMode) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("layout_mode_custom")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Custom Grid",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (showCustomMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "Up to 30 / sheet",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (!showCustomMode) {
                // Category Filter Chips
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = categoryFilter == null,
                                onClick = { categoryFilter = null },
                                label = { Text("All Layouts") }
                            )
                        }
                        items(
                            listOf(
                                LayoutCategory.MULTI_SLIDE,
                                LayoutCategory.QUICK_NOTE,
                                LayoutCategory.A4_BOOK
                            )
                        ) { cat ->
                            FilterChip(
                                selected = categoryFilter == cat,
                                onClick = { categoryFilter = cat },
                                label = { Text(cat.label) }
                            )
                        }
                    }
                }

                // 2-Column Rich Visual Layout Cards
                val pairs = presetList.chunked(2)
                items(pairs.size) { rowIdx ->
                    val pair = pairs[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { preset ->
                            val isSelected = state.config.preset == preset
                            val sheetsCount = state.config.copy(preset = preset)
                                .calculateOutputSheetCount(state.includedPages.size)
                            val savedPct = state.config.copy(preset = preset)
                                .calculatePaperSavedPercent(state.includedPages.size)

                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("preset_option_${preset.name.lowercase()}")
                                    .clickable { onSelectPreset(preset) },
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (preset.badge != null) {
                                            SmallMetricPill(
                                                text = preset.badge,
                                                containerColor = if (preset == LayoutPreset.SLIDES_6 || preset == LayoutPreset.SLIDES_8) {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                },
                                                contentColor = if (preset == LayoutPreset.SLIDES_6 || preset == LayoutPreset.SLIDES_8) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                }
                                            )
                                        } else {
                                            Text(
                                                text = preset.defaultOrientation.title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (isSelected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Filled.Check,
                                                    contentDescription = "Selected",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }

                                    LayoutSchematicPreview(
                                        preset = preset,
                                        isSelected = isSelected,
                                        modifier = Modifier
                                            .height(92.dp)
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                    )

                                    Text(
                                        text = preset.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = preset.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "$sheetsCount sheet${if (sheetsCount != 1) "s" else ""}${if (savedPct > 0) " · -$savedPct% paper" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // Custom Grid Builder
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "${state.config.customRows} × ${state.config.customCols} Custom Grid",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${state.config.slidesPerSheet} slides per sheet → ${state.totalOutputSheets} sheets",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LayoutSchematicPreview(
                                    preset = LayoutPreset.CUSTOM,
                                    customRows = state.config.customRows,
                                    customCols = state.config.customCols,
                                    orientation = state.config.orientation,
                                    isSelected = true,
                                    modifier = Modifier.size(64.dp)
                                )
                            }

                            WizardSlider("Rows", "${state.config.customRows}", state.config.customRows.toFloat(), 1f..6f, 4) { v ->
                                onUpdateConfig { it.copy(preset = LayoutPreset.CUSTOM, customRows = v.roundToInt()) }
                            }
                            WizardSlider("Columns", "${state.config.customCols}", state.config.customCols.toFloat(), 1f..5f, 3) { v ->
                                onUpdateConfig { it.copy(preset = LayoutPreset.CUSTOM, customCols = v.roundToInt()) }
                            }

                            Text("Orientation", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PageOrientation.entries.forEach { orient ->
                                    FilterChip(
                                        selected = state.config.orientation == orient,
                                        onClick = { onUpdateConfig { it.copy(orientation = orient) } },
                                        label = { Text(orient.title) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Text("Reading Order", style = MaterialTheme.typography.labelLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReadingOrder.entries.forEach { order ->
                                    FilterChip(
                                        selected = state.config.readingOrder == order,
                                        onClick = { onUpdateConfig { it.copy(readingOrder = order) } },
                                        label = { Text(order.title) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sticky Continue Button
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp
        ) {
            Button(
                onClick = onContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(52.dp)
                    .testTag("wizard_step3_next_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Continue with ${state.config.preset.title} (${state.totalOutputSheets} sheets)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun StepOutputPreviewContent(
    state: StudioUiState,
    onUpdateConfig: ((PrintConfig) -> PrintConfig) -> Unit,
    onToggleOriginalCompare: () -> Unit,
    onChangeSheetIndex: (Int) -> Unit,
    onRequestExport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showZoomDialog by remember { mutableStateOf(false) }

    val cleanEnabled = state.config.cleanMode != CleanMode.ORIGINAL

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Live A4 Output Preview Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Savings + Before/After Toggle Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmallMetricPill(
                            text = "${state.includedPages.size} slides → ${state.totalOutputSheets} ${state.config.paperSize.title} (${state.paperSavedPercent}% less paper)",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )

                        Surface(
                            onClick = onToggleOriginalCompare,
                            shape = RoundedCornerShape(20.dp),
                            color = if (state.showOriginalCompare) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("compare_before_after_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Compare,
                                    contentDescription = "Before and After",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (state.showOriginalCompare) "BEFORE" else "AFTER",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Crisp Sheet Preview (strictly bounded inside available card width & height — zero edge clipping)
                    val sheetAspect = if (state.config.orientation == PageOrientation.PORTRAIT) {
                        state.config.paperSize.widthPt.toFloat() / state.config.paperSize.heightPt.toFloat()
                    } else {
                        state.config.paperSize.heightPt.toFloat() / state.config.paperSize.widthPt.toFloat()
                    }

                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        val maxPreviewHeight = 290.dp
                        val widthFromHeight = maxPreviewHeight * sheetAspect
                        val previewWidth = if (widthFromHeight <= maxWidth) widthFromHeight else maxWidth
                        val previewHeight = previewWidth / sheetAspect

                        Box(
                            modifier = Modifier
                                .size(width = previewWidth, height = previewHeight)
                                .shadow(elevation = 6.dp, shape = RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White)
                                .clickable { if (state.previewBitmap != null) showZoomDialog = true },
                            contentAlignment = Alignment.Center
                        ) {
                            state.previewBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Live printable sheet preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            // Fullscreen Zoom button
                            IconButton(
                                onClick = { if (state.previewBitmap != null) showZoomDialog = true },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.88f))
                            ) {
                                Icon(
                                    Icons.Filled.ZoomIn,
                                    contentDescription = "Zoom preview",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }

                            if (state.isRenderingPreview) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xCC0F172A))
                                        .padding(6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    // Sheet Pagination
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconButton(
                            onClick = { onChangeSheetIndex(state.currentSheetIndex - 1) },
                            enabled = state.currentSheetIndex > 0,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous sheet")
                        }
                        Text(
                            text = "Page ${state.currentSheetIndex + 1} of ${state.totalOutputSheets.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { onChangeSheetIndex(state.currentSheetIndex + 1) },
                            enabled = state.currentSheetIndex + 1 < state.totalOutputSheets,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next sheet")
                        }
                    }
                }
            }

            // Print Style Selector (B&W Smart Print Recommended vs Colour Print)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Print Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PrintStyleCard(
                        title = "B&W Print",
                        subtitle = "Crisp & balanced · Recommended",
                        badge = "RECOMMENDED",
                        icon = Icons.Filled.Contrast,
                        selected = state.config.colorMode == ColorMode.BLACK_AND_WHITE,
                        onClick = { onUpdateConfig { it.copy(colorMode = ColorMode.BLACK_AND_WHITE) } },
                        testTag = "color_mode_black_and_white",
                        modifier = Modifier.weight(1f)
                    )
                    PrintStyleCard(
                        title = "Colour Print",
                        subtitle = "Keep diagram & pen colors",
                        badge = null,
                        icon = Icons.Filled.Palette,
                        selected = state.config.colorMode == ColorMode.COLOR,
                        onClick = { onUpdateConfig { it.copy(colorMode = ColorMode.COLOR) } },
                        testTag = "color_mode_color",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Simple Quick Switches: Slide Borders & Clean Dark Background
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickTogglePill(
                    label = "Slide Border",
                    checked = state.config.showBorders,
                    onCheckedChange = { onUpdateConfig { cfg -> cfg.copy(showBorders = it) } },
                    modifier = Modifier.weight(1f)
                )
                QuickTogglePill(
                    label = "White Paper",
                    checked = cleanEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateConfig { cfg ->
                            cfg.copy(cleanMode = if (enabled) CleanMode.DEEP_CLEAN else CleanMode.ORIGINAL)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }

        // Sticky Build & Save PDF CTA
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp
        ) {
            Button(
                onClick = onRequestExport,
                enabled = state.source != null && state.includedPages.isNotEmpty() && state.exportProgress == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(54.dp)
                    .testTag("studio_export_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Build & Save Printable PDF",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    // Full-screen zoom preview dialog
    if (showZoomDialog && state.previewBitmap != null) {
        Dialog(onDismissRequest = { showZoomDialog = false }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0F172A),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Sheet ${state.currentSheetIndex + 1} of ${state.totalOutputSheets}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(onClick = { showZoomDialog = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = Color.White)
                        }
                    }
                    Image(
                        bitmap = state.previewBitmap.asImageBitmap(),
                        contentDescription = "Zoomed printable sheet",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(480.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

@Composable
private fun PrintStyleCard(
    title: String,
    subtitle: String,
    badge: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .testTag(testTag)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                if (badge != null) {
                    SmallMetricPill(
                        text = badge,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2
            )
        }
    }
}

@Composable
private fun QuickTogglePill(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun WizardSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = valueRange, steps = steps)
    }
}
