package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.ConvertedPdfEntity
import com.example.model.LayoutPreset
import com.example.model.PrintConfig
import com.example.ui.components.SmallMetricPill
import com.example.ui.components.formatFileSize
import com.example.viewmodel.StudioUiState
import com.example.viewmodel.WizardStep

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintStudioScreen(
    state: StudioUiState,
    onStepBackOrExit: () -> Unit,
    onAddMorePdfs: () -> Unit,
    onRemovePdf: (String) -> Unit,
    onMovePdf: (String, Int) -> Unit,
    onTrySample: () -> Unit,
    onProceedToPickPages: () -> Unit,
    onGoToStep: (WizardStep) -> Unit,
    onSelectPreset: (LayoutPreset) -> Unit,
    onUpdateConfig: ((PrintConfig) -> PrintConfig) -> Unit,
    onToggleOriginalCompare: () -> Unit,
    onChangeSheetIndex: (Int) -> Unit,
    onTogglePageIncluded: (Int) -> Unit,
    onInsertBlankAfter: (Int?) -> Unit,
    onRemoveBlankPage: (Int) -> Unit,
    onSelectAllPages: () -> Unit,
    onInvertPageSelection: () -> Unit,
    onKeepOddPages: () -> Unit,
    onKeepEvenPages: () -> Unit,
    onApplyPageRange: (String) -> Boolean,
    onMovePage: (Int, Int) -> Unit,
    quotaInfoLabel: String,
    onExportPdf: (String) -> Unit,
    onOpenPdf: (ConvertedPdfEntity) -> Unit,
    onShareWhatsApp: (ConvertedPdfEntity) -> Unit,
    onSharePdf: (ConvertedPdfEntity) -> Unit,
    onDismissExportSheet: () -> Unit,
    onBackToHome: () -> Unit,
    onClearError: () -> Unit
) {
    var showExportDialog by remember { mutableStateOf(false) }
    var isPagesGridView by remember { mutableStateOf(true) }

    BackHandler(onBack = onStepBackOrExit)

    val stepSubtitle = when (state.wizardStep) {
        WizardStep.SELECT_PDFS -> "Step 1 of 4 · Add 1 or multiple lecture PDFs"
        WizardStep.PICK_PAGES -> "Step 2 of 4 · Tap to remove slides or add blank notes"
        WizardStep.CHOOSE_LAYOUT -> "Step 3 of 4 · Choose slides per A4 sheet"
        WizardStep.OUTPUT_PREVIEW -> "Step 4 of 4 · Preview, pick B&W or Colour, and save"
    }

    Scaffold(
        topBar = {
            WizardTopBar(
                step = state.wizardStep,
                subtitle = stepSubtitle,
                onBack = onStepBackOrExit
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                when (state.wizardStep) {
                    WizardStep.SELECT_PDFS -> StepSelectPdfsContent(
                        state = state,
                        onAddMorePdfs = onAddMorePdfs,
                        onRemovePdf = onRemovePdf,
                        onMovePdf = onMovePdf,
                        onTrySample = onTrySample,
                        onNext = onProceedToPickPages
                    )

                    WizardStep.PICK_PAGES -> StepPickPagesContent(
                        state = state,
                        isGridView = isPagesGridView,
                        onToggleViewMode = { isPagesGridView = it },
                        onTogglePage = onTogglePageIncluded,
                        onInsertBlankAfter = onInsertBlankAfter,
                        onRemoveBlankPage = onRemoveBlankPage,
                        onSelectAll = onSelectAllPages,
                        onInvertSelection = onInvertPageSelection,
                        onKeepOddOnly = onKeepOddPages,
                        onKeepEvenOnly = onKeepEvenPages,
                        onApplyRange = onApplyPageRange,
                        onMovePage = onMovePage,
                        onContinue = { onGoToStep(WizardStep.CHOOSE_LAYOUT) }
                    )

                    WizardStep.CHOOSE_LAYOUT -> StepChooseLayoutContent(
                        state = state,
                        onSelectPreset = onSelectPreset,
                        onUpdateConfig = onUpdateConfig,
                        onContinue = { onGoToStep(WizardStep.OUTPUT_PREVIEW) }
                    )

                    WizardStep.OUTPUT_PREVIEW -> StepOutputPreviewContent(
                        state = state,
                        onUpdateConfig = onUpdateConfig,
                        onToggleOriginalCompare = onToggleOriginalCompare,
                        onChangeSheetIndex = onChangeSheetIndex,
                        onRequestExport = { showExportDialog = true }
                    )
                }
            }

            // Document Loading Overlay
            AnimatedVisibility(visible = state.isLoadingDocument, modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x880F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Reading PDF pages…", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            // Export Progress Overlay
            AnimatedVisibility(visible = state.exportProgress != null, modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x990F172A)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .padding(24.dp)
                            .widthIn(max = 340.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Building Printable PDF", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(
                                progress = { state.exportProgress ?: 0f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = state.exportStatusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Export Filename Dialog
    if (showExportDialog) {
        val defaultName = remember(state.source?.displayName, state.config.preset) {
            "${state.source?.displayName ?: "LectureNotes"}_${state.config.preset.title.replace(" ", "")}"
        }
        var fileName by remember(defaultName) { mutableStateOf(defaultName) }

        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("Save Printable PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${state.includedPages.size} slides → ${state.totalOutputSheets} ${state.config.paperSize.title} sheets (${state.config.colorMode.title}, ${state.config.exportDpi.dpi} DPI)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = quotaInfoLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("PDF File Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_filename_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExportDialog = false
                        onExportPdf(fileName)
                    },
                    modifier = Modifier.testTag("confirm_export_pdf_btn")
                ) {
                    Text("Build PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Export Complete Sheet — Open PDF, WhatsApp Share, Share PDF, and Back to Home
    state.lastExportedEntity?.let { exported ->
        ModalBottomSheet(
            onDismissRequest = onDismissExportSheet,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 6.dp, bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "PDF complete",
                    tint = Color(0xFF1FA971),
                    modifier = Modifier.size(56.dp)
                )

                Text(
                    text = "PDF Saved Successfully!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "${exported.title}.pdf · ${formatFileSize(exported.fileSizeBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallMetricPill(
                        text = "${exported.sourcePageCount} slides → ${exported.outputSheetCount} sheets",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    if (exported.paperSavedPercent > 0) {
                        SmallMetricPill(
                            text = "${exported.paperSavedPercent}% less paper",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // 1. Open PDF (Primary Pink CTA)
                Button(
                    onClick = { onOpenPdf(exported) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("export_success_open_pdf_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Open PDF",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                // 2. WhatsApp Share & Share PDF
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onShareWhatsApp(exported) },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_success_whatsapp_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1FA971),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "WhatsApp Share",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = { onSharePdf(exported) },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("export_success_share_pdf_btn"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            Icons.Filled.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Share PDF",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                // 3. Back to Home
                FilledTonalButton(
                    onClick = onBackToHome,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("export_success_back_home_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Home, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Back to Home",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    // Error Dialog
    state.errorMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = onClearError,
            title = { Text("Notice") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = onClearError) { Text("OK") }
            }
        )
    }
}
