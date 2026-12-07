package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ConvertedPdfEntity
import com.example.firebase.AppPricingConfig
import com.example.firebase.DEFAULT_FREE_CONVERSIONS
import com.example.firebase.PaymentRequest
import com.example.firebase.UserAccount
import com.example.model.LayoutPreset
import com.example.ui.components.ConvertedPdfCard
import com.example.ui.components.LayoutSchematicPreview

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    recentFiles: List<ConvertedPdfEntity>,
    account: UserAccount?,
    effectiveFreeConversionsLeft: Int,
    isDeviceTrialExhausted: Boolean,
    pricingConfig: AppPricingConfig,
    latestPayment: PaymentRequest?,
    onOpenPaywall: () -> Unit,
    onImportPdf: (LayoutPreset?) -> Unit,
    onImportImages: (LayoutPreset?) -> Unit,
    onTrySampleLecture: (LayoutPreset?) -> Unit,
    onOpenFile: (ConvertedPdfEntity) -> Unit,
    onPrintFile: (ConvertedPdfEntity) -> Unit,
    onShareFile: (ConvertedPdfEntity) -> Unit,
    onSaveCopyFile: (ConvertedPdfEntity) -> Unit,
    onViewAllFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingPresetForImport by remember { mutableStateOf<LayoutPreset?>(null) }

    val totalSheetsSaved = remember(recentFiles) {
        recentFiles.sumOf { (it.sourcePageCount - it.outputSheetCount).coerceAtLeast(0) }
    }
    val estimatedRupeesSaved = remember(totalSheetsSaved) { totalSheetsSaved * 2 }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Brand Header Row with new crisp white app logo
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 2.dp,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_smart_printable_app_logo),
                                contentDescription = "Smart Printable logo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(3.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Smart Printable",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Multi-Slide Notes & Backlog Studio",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val isPremium = account?.hasActivePremium == true
                    val freeLeft = effectiveFreeConversionsLeft
                    Surface(
                        onClick = onOpenPaywall,
                        shape = RoundedCornerShape(20.dp),
                        color = when {
                            isPremium -> MaterialTheme.colorScheme.secondary
                            freeLeft > 0 -> MaterialTheme.colorScheme.primaryContainer
                            else -> Color(0xFFF59E0B)
                        },
                        contentColor = when {
                            isPremium -> MaterialTheme.colorScheme.onSecondary
                            freeLeft > 0 -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> Color(0xFF1F1600)
                        },
                        modifier = Modifier.testTag("home_plan_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isPremium) Icons.Filled.WorkspacePremium else Icons.Filled.Lock,
                                contentDescription = "Plan status",
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = when {
                                    isPremium -> "PRO · ${account?.remainingPremiumDays ?: 0}d"
                                    freeLeft > 0 -> "$freeLeft Free Left"
                                    else -> "Buy Pro ₹${pricingConfig.priceInr}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Quota / Pending Payment Banner
            if (account != null && !account.hasActivePremium && (effectiveFreeConversionsLeft <= 0 || latestPayment?.status == "pending" || latestPayment?.status == "rejected")) {
                item {
                    val isPending = latestPayment?.status == "pending"
                    val isRejected = latestPayment?.status == "rejected"
                    Surface(
                        onClick = onOpenPaywall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_upgrade_banner"),
                        shape = MaterialTheme.shapes.medium,
                        color = when {
                            isPending -> Color(0xFFFFF8E1)
                            isRejected -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.primary
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                isPending -> Color(0xFFF59E0B)
                                isRejected -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isPending -> "Payment Verification in Progress"
                                        isRejected -> "Screenshot Rejected — Re-upload Now"
                                        isDeviceTrialExhausted -> "Free Limit Reached on This Device"
                                        else -> "Free Conversions Finished"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        isPending -> Color(0xFF92400E)
                                        isRejected -> MaterialTheme.colorScheme.onErrorContainer
                                        else -> Color.White
                                    }
                                )
                                Text(
                                    text = when {
                                        isPending -> "Your ₹${latestPayment?.amountInr ?: pricingConfig.priceInr} payment screenshot has been submitted. Admin will verify and activate your Premium access shortly (usually within 24 hours)."
                                        isRejected -> latestPayment?.rejectionReason?.ifBlank { "Tap to upload a clear payment screenshot showing UTR / Transaction ID." } ?: "Tap to retry."
                                        isDeviceTrialExhausted -> "Upgrade to Premium for ₹${pricingConfig.priceInr} (${pricingConfig.durationDays} days unlimited) to continue converting PDFs."
                                        else -> "Unlock ${pricingConfig.durationDays} days unlimited for ₹${pricingConfig.priceInr} via UPI screenshot."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when {
                                        isPending -> Color(0xFF78350F)
                                        isRejected -> MaterialTheme.colorScheme.onErrorContainer
                                        else -> Color(0xFFDBEAFE)
                                    }
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "Open Premium",
                                tint = when {
                                    isPending -> Color(0xFFB45309)
                                    isRejected -> MaterialTheme.colorScheme.error
                                    else -> Color.White
                                }
                            )
                        }
                    }
                }
            }

            // Bright Modern Academic Cobalt Hero Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF1D4ED8),
                                        Color(0xFF2563EB),
                                        Color(0xFF0284C7)
                                    )
                                )
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0x2EFFFFFF)
                            ) {
                                Text(
                                    text = "MULTI-PDF · SMART B&W · ZERO HASSLE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Combine Lecture PDFs.\nPrint More on Fewer Pages.",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Ideal for Physics Wallah, Next Topper & online classes. Clean dark boards, pick pages, and cut print shop costs by up to 83%.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE0F2FE)
                            )
                            Spacer(modifier = Modifier.height(16.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onImportPdf(null) },
                                    modifier = Modifier
                                        .weight(1.35f)
                                        .height(48.dp)
                                        .testTag("import_pdf_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color(0xFF1D4ED8)
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PictureAsPdf,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Select PDFs", fontWeight = FontWeight.Bold)
                                }

                                OutlinedButton(
                                    onClick = { onImportImages(null) },
                                    modifier = Modifier
                                        .weight(0.95f)
                                        .height(48.dp)
                                        .testTag("import_images_button"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.2.dp, Color(0xBBFFFFFF)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Image,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Photos", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // Backlog Cover Highlight Card (Emerald Study Accent)
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backlog_cover_card")
                        .clickable { onImportPdf(LayoutPreset.SLIDES_6) },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.secondary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Layers,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Backlog Cover Mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondary
                                ) {
                                    Text(
                                        text = "MULTI-PDF",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Merge multiple missed lectures into one crisp 6-slide B&W printable booklet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f)
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Start Backlog Cover",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }

            // Try Demo Sample Strip
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("try_sample_lecture_card")
                        .clickable { onTrySampleLecture(null) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Try Demo Lecture (8 Dark Slides)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Test the 4-step wizard & smart B&W preview immediately",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Open sample lecture",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Student Print Cost & Paper Savings Impact Strip
            if (recentFiles.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatBadgeCard(
                            value = "${recentFiles.size}",
                            label = "PDFs Built",
                            modifier = Modifier.weight(1f)
                        )
                        StatBadgeCard(
                            value = "$totalSheetsSaved",
                            label = "Pages Saved",
                            modifier = Modifier.weight(1f)
                        )
                        StatBadgeCard(
                            value = "₹$estimatedRupeesSaved",
                            label = "Est. Saved",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Printable Presets Gallery (Upgraded attractive cards)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Printable Presets",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Pick a layout to start your 4-step print flow",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                val featuredPresets = listOf(
                    FeaturedPresetCardData(
                        preset = LayoutPreset.SLIDES_6,
                        badge = "★ RECOMMENDED",
                        savingsTag = "83% less paper",
                        description = "Best all-round balance for daily lectures",
                        accentSecondary = true
                    ),
                    FeaturedPresetCardData(
                        preset = LayoutPreset.SLIDES_8,
                        badge = "BACKLOG SAVER",
                        savingsTag = "87% less paper",
                        description = "Fit marathon & revision classes cheaply",
                        accentSecondary = true
                    ),
                    FeaturedPresetCardData(
                        preset = LayoutPreset.SLIDES_4,
                        badge = "BEST READING",
                        savingsTag = "75% less paper",
                        description = "Big, crystal-clear diagrams & formulas",
                        accentSecondary = false
                    ),
                    FeaturedPresetCardData(
                        preset = LayoutPreset.QUICK_NOTE_4_RIGHT,
                        badge = "QUICK NOTE",
                        savingsTag = "Ruled margin",
                        description = "4 slides + lined right column to write",
                        accentSecondary = false
                    ),
                    FeaturedPresetCardData(
                        preset = LayoutPreset.BOOK_2_SPREAD,
                        badge = "BOOKLET",
                        savingsTag = "50% less paper",
                        description = "2-up side-by-side book fold style",
                        accentSecondary = false
                    ),
                    FeaturedPresetCardData(
                        preset = LayoutPreset.CUSTOM,
                        badge = "CUSTOM GRID",
                        savingsTag = "Up to 30/sheet",
                        description = "Set your own rows & columns freely",
                        accentSecondary = false
                    )
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    featuredPresets.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { item ->
                                PresetHighlightCard(
                                    data = item,
                                    onClick = { pendingPresetForImport = item.preset },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Recent Conversions
            if (recentFiles.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Printable PDFs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        TextButton(onClick = onViewAllFiles) {
                            Text("See all (${recentFiles.size})")
                        }
                    }
                }

                items(recentFiles.take(3), key = { it.id }) { file ->
                    ConvertedPdfCard(
                        entity = file,
                        onOpen = { onOpenFile(file) },
                        onPrint = { onPrintFile(file) },
                        onShare = { onShareFile(file) },
                        onSaveCopy = { onSaveCopyFile(file) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    // Bottom sheet when tapping a specific preset on Home
    pendingPresetForImport?.let { chosenPreset ->
        ModalBottomSheet(
            onDismissRequest = { pendingPresetForImport = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LayoutSchematicPreview(
                        preset = chosenPreset,
                        isSelected = true,
                        modifier = Modifier.size(58.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(
                            text = chosenPreset.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Select 1 or multiple PDFs to format with this preset",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = {
                        val p = chosenPreset
                        pendingPresetForImport = null
                        onImportPdf(p)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sheet_pick_pdf_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Select PDF Files (Multiple Supported)", fontWeight = FontWeight.Bold)
                }

                FilledTonalButton(
                    onClick = {
                        val p = chosenPreset
                        pendingPresetForImport = null
                        onImportImages(p)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("sheet_pick_images_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pick Slide Photos / Screenshots")
                }

                OutlinedButton(
                    onClick = {
                        val p = chosenPreset
                        pendingPresetForImport = null
                        onTrySampleLecture(p)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sheet_try_sample_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Try with Demo Lecture")
                }
            }
        }
    }
}

private data class FeaturedPresetCardData(
    val preset: LayoutPreset,
    val badge: String,
    val savingsTag: String,
    val description: String,
    val accentSecondary: Boolean
)

@Composable
private fun PresetHighlightCard(
    data: FeaturedPresetCardData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .testTag("home_preset_${data.preset.name.lowercase()}")
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (data.accentSecondary) 1.2.dp else 1.dp,
            color = if (data.accentSecondary) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(13.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (data.accentSecondary) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        }
                    ) {
                        Text(
                            text = data.badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (data.accentSecondary) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = data.savingsTag,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                LayoutSchematicPreview(
                    preset = data.preset,
                    isSelected = data.accentSecondary,
                    modifier = Modifier.size(50.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = data.preset.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = data.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2
            )
        }
    }
}

@Composable
private fun StatBadgeCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
