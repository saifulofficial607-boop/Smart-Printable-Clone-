package com.example.ui.screens

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.firebase.AppPricingConfig
import com.example.firebase.ImageBase64Helper
import com.example.firebase.PaymentRequest
import com.example.firebase.UserAccount
import com.example.ui.components.SmallMetricPill
import com.example.ui.components.formatShortDate
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    allRequests: List<PaymentRequest>,
    allUsers: List<UserAccount>,
    pricingConfig: AppPricingConfig,
    isActionBusy: Boolean,
    onApproveRequest: (PaymentRequest) -> Unit,
    onRejectRequest: (requestId: String, reason: String) -> Unit,
    onSavePricingConfig: (AppPricingConfig) -> Unit,
    onBack: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val pendingCount = remember(allRequests) { allRequests.count { it.status == "pending" } }

    BackHandler(onBack = onBack)

    val tabs = listOf(
        "Requests${if (pendingCount > 0) " ($pendingCount)" else ""}" to Icons.Filled.ReceiptLong,
        "Earnings" to Icons.Filled.BarChart,
        "QR & Price" to Icons.Filled.QrCode2
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Admin Dashboard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "$pendingCount pending · ${allUsers.size} students",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("admin_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TabRow(
                selectedTabIndex = activeTab,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                tabs.forEachIndexed { idx, (label, icon) ->
                    Tab(
                        selected = activeTab == idx,
                        onClick = { activeTab = idx },
                        modifier = Modifier.testTag("admin_tab_$idx"),
                        text = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) {
                when (activeTab) {
                    0 -> AdminRequestsTab(
                        requests = allRequests,
                        isBusy = isActionBusy,
                        onApprove = onApproveRequest,
                        onReject = onRejectRequest
                    )
                    1 -> AdminEarningsTab(
                        requests = allRequests,
                        users = allUsers
                    )
                    2 -> AdminQrPricingTab(
                        pricingConfig = pricingConfig,
                        isBusy = isActionBusy,
                        onSave = onSavePricingConfig
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminRequestsTab(
    requests: List<PaymentRequest>,
    isBusy: Boolean,
    onApprove: (PaymentRequest) -> Unit,
    onReject: (String, String) -> Unit
) {
    var statusFilter by remember { mutableStateOf("pending") }
    var fullScreenBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rejectingRequest by remember { mutableStateOf<PaymentRequest?>(null) }

    val filtered = remember(requests, statusFilter) {
        if (statusFilter == "all") requests else requests.filter { it.status == statusFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filters = listOf("pending" to "Pending", "approved" to "Approved", "rejected" to "Rejected", "all" to "All")
                items(filters) { (key, label) ->
                    val count = if (key == "all") requests.size else requests.count { it.status == key }
                    FilterChip(
                        selected = statusFilter == key,
                        onClick = { statusFilter = key },
                        label = { Text("$label ($count)") },
                        modifier = Modifier.testTag("admin_filter_$key")
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("No $statusFilter payment requests", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "New student UPI screenshots appear here in real time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { req ->
                val proofBmp = remember(req.id, req.proofImageBase64) {
                    ImageBase64Helper.decodeBase64ToBitmap(req.proofImageBase64)
                }
                val createdMs = req.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_request_card_${req.id}"),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = req.userName.ifBlank { "Student" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = req.userEmail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "₹${req.amountInr} · ${req.durationDays} days · ${formatShortDate(createdMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            SmallMetricPill(
                                text = req.status.uppercase(),
                                containerColor = when (req.status) {
                                    "approved" -> Color(0xFFD1FAE5)
                                    "rejected" -> Color(0xFFFEE2E2)
                                    else -> Color(0xFFFEF3C7)
                                },
                                contentColor = when (req.status) {
                                    "approved" -> Color(0xFF065F46)
                                    "rejected" -> Color(0xFF991B1B)
                                    else -> Color(0xFF92400E)
                                }
                            )
                        }

                        // Tappable Screenshot Proof
                        if (proofBmp != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { fullScreenBitmap = proofBmp },
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = proofBmp.asImageBitmap(),
                                    contentDescription = "Payment screenshot from ${req.userName}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xCC0F172A)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.ZoomIn,
                                            contentDescription = "Zoom screenshot",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text("Tap to inspect", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                }
                            }
                        }

                        if (req.status == "rejected" && req.rejectionReason.isNotBlank()) {
                            Text(
                                text = "Reason: ${req.rejectionReason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (req.status == "pending") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { rejectingRequest = req },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("admin_reject_btn_${req.id}"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Reject")
                                }
                                Button(
                                    onClick = { onApprove(req) },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(48.dp)
                                        .testTag("admin_approve_btn_${req.id}"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color(0xFF1FA971),
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Approve (+${req.durationDays}d)", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Full-screen Screenshot Viewer
    fullScreenBitmap?.let { bmp ->
        Dialog(onDismissRequest = { fullScreenBitmap = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF0B1220),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Payment Screenshot", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { fullScreenBitmap = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = Color.White)
                        }
                    }
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Full payment screenshot",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(460.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
            }
        }
    }

    // Reject Reason Dialog
    rejectingRequest?.let { req ->
        var reason by remember { mutableStateOf("Payment screenshot unclear or not received.") }
        AlertDialog(
            onDismissRequest = { rejectingRequest = null },
            title = { Text("Reject Payment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Provide a short reason for ${req.userName} (${req.userEmail}):",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it.take(200) },
                        label = { Text("Rejection reason") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onReject(req.id, reason)
                        rejectingRequest = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Confirm Reject")
                }
            },
            dismissButton = {
                TextButton(onClick = { rejectingRequest = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdminEarningsTab(
    requests: List<PaymentRequest>,
    users: List<UserAccount>
) {
    val now = System.currentTimeMillis()
    val approved = remember(requests) { requests.filter { it.status == "approved" } }
    val activePremiumCount = remember(users, now) { users.count { it.premiumUntilMs > now } }

    fun sumSince(windowMs: Long?): Int {
        val cutoff = windowMs?.let { now - it } ?: 0L
        return approved.filter { req ->
            val ts = (req.decidedAt ?: req.createdAt)?.toDate()?.time ?: 0L
            ts >= cutoff
        }.sumOf { it.amountInr }
    }

    val startOfToday = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todayRev = remember(approved, startOfToday) {
        approved.filter { ((it.decidedAt ?: it.createdAt)?.toDate()?.time ?: 0L) >= startOfToday }
            .sumOf { it.amountInr }
    }
    val weekRev = remember(approved) { sumSince(7L * 86_400_000L) }
    val monthRev = remember(approved) { sumSince(30L * 86_400_000L) }
    val yearRev = remember(approved) { sumSince(365L * 86_400_000L) }
    val allTimeRev = remember(approved) { approved.sumOf { it.amountInr } }

    // Build 7-day bar buckets
    val dailyBuckets = remember(approved) {
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, -daysAgo)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val start = cal.timeInMillis
            val end = start + 86_400_000L
            val amount = approved.filter {
                val ts = (it.decidedAt ?: it.createdAt)?.toDate()?.time ?: 0L
                ts in start until end
            }.sumOf { it.amountInr }
            dayFormat.format(Date(start)) to amount
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Highlight All-Time Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("All-Time Verified Revenue", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f))
                Text(
                    text = "₹$allTimeRev",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Text(
                    text = "${approved.size} approved payments · $activePremiumCount active Premium students",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                )
            }
        }

        // Revenue Timeframes Grid
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RevenueStatCard("Today", "₹$todayRev", Modifier.weight(1f))
            RevenueStatCard("Last 7 Days", "₹$weekRev", Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RevenueStatCard("Last 30 Days", "₹$monthRev", Modifier.weight(1f))
            RevenueStatCard("Last 12 Months", "₹$yearRev", Modifier.weight(1f))
        }

        // Student KPIs
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RevenueStatCard("Total Students", "${users.size}", Modifier.weight(1f))
            RevenueStatCard("Active Premium", "$activePremiumCount", Modifier.weight(1f))
            RevenueStatCard("Paid Orders", "${approved.size}", Modifier.weight(1f))
        }

        // 7-Day Bar Chart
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
                Text("Last 7 Days Revenue (₹)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val maxVal = (dailyBuckets.maxOfOrNull { it.second } ?: 0).coerceAtLeast(25)
                val barColor = MaterialTheme.colorScheme.secondary
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                ) {
                    val count = dailyBuckets.size
                    val slotW = size.width / count
                    val barW = slotW * 0.52f
                    dailyBuckets.forEachIndexed { i, (_, amt) ->
                        val left = i * slotW + (slotW - barW) / 2f
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(left, 0f),
                            size = Size(barW, size.height),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        val frac = (amt.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                        val h = size.height * frac
                        if (h > 2f) {
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(left, size.height - h),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    dailyBuckets.forEach { (day, amt) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("₹$amt", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text(day, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RevenueStatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun AdminQrPricingTab(
    pricingConfig: AppPricingConfig,
    isBusy: Boolean,
    onSave: (AppPricingConfig) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var upiId by remember(pricingConfig.upiId) { mutableStateOf(pricingConfig.upiId) }
    var payeeName by remember(pricingConfig.payeeName) { mutableStateOf(pricingConfig.payeeName) }
    var priceInr by remember(pricingConfig.priceInr) { mutableStateOf(pricingConfig.priceInr.toString()) }
    var originalPriceInr by remember(pricingConfig.originalPriceInr) { mutableStateOf(pricingConfig.originalPriceInr.toString()) }
    var durationDays by remember(pricingConfig.durationDays) { mutableStateOf(pricingConfig.durationDays.toString()) }
    var freeLimit by remember(pricingConfig.freePageLimit) { mutableStateOf(pricingConfig.freePageLimit.toString()) }
    var premLimit by remember(pricingConfig.premiumPageLimit) { mutableStateOf(pricingConfig.premiumPageLimit.toString()) }
    var supportEmail by remember(pricingConfig.supportEmail) { mutableStateOf(pricingConfig.supportEmail) }
    var customQrBase64 by remember(pricingConfig.customQrBase64) { mutableStateOf(pricingConfig.customQrBase64) }
    var isProcessingQr by remember { mutableStateOf(false) }

    val qrPreviewBmp = remember(customQrBase64) {
        if (customQrBase64.isNotBlank()) ImageBase64Helper.decodeBase64ToBitmap(customQrBase64) else null
    }

    val qrPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessingQr = true
                val encoded = ImageBase64Helper.compressUriToBase64(context, uri, maxDimPx = 640)
                if (encoded != null) {
                    customQrBase64 = encoded
                } else {
                    Toast.makeText(context, "Could not read QR image", Toast.LENGTH_SHORT).show()
                }
                isProcessingQr = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Live UPI QR Code", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(180.dp)
                ) {
                    if (qrPreviewBmp != null) {
                        Image(
                            bitmap = qrPreviewBmp.asImageBitmap(),
                            contentDescription = "Custom UPI QR",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_upi_qr_default),
                            contentDescription = "Default UPI QR",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            qrPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        enabled = !isProcessingQr
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isProcessingQr) "Optimizing…" else "Change QR Image")
                    }
                    if (customQrBase64.isNotBlank()) {
                        TextButton(onClick = { customQrBase64 = "" }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = upiId,
            onValueChange = { upiId = it.take(100) },
            label = { Text("Merchant UPI ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("admin_upi_input")
        )
        OutlinedTextField(
            value = payeeName,
            onValueChange = { payeeName = it.take(60) },
            label = { Text("Payee Display Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = priceInr,
                onValueChange = { priceInr = it.filter(Char::isDigit).take(4) },
                label = { Text("Price (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("admin_price_input")
            )
            OutlinedTextField(
                value = originalPriceInr,
                onValueChange = { originalPriceInr = it.filter(Char::isDigit).take(4) },
                label = { Text("MRP Strike (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = durationDays,
                onValueChange = { durationDays = it.filter(Char::isDigit).take(3) },
                label = { Text("Validity (Days)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = freeLimit,
                onValueChange = { freeLimit = it.filter(Char::isDigit).take(4) },
                label = { Text("Free Max Pages") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = premLimit,
                onValueChange = { premLimit = it.filter(Char::isDigit).take(4) },
                label = { Text("Pro Max Pages") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = supportEmail,
            onValueChange = { supportEmail = it.take(120) },
            label = { Text("Support Email") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val updated = AppPricingConfig(
                    upiId = upiId.trim().ifBlank { pricingConfig.upiId },
                    payeeName = payeeName.trim().ifBlank { "Smart Printable" },
                    priceInr = (priceInr.toIntOrNull() ?: pricingConfig.priceInr).coerceIn(1, 9999),
                    originalPriceInr = (originalPriceInr.toIntOrNull() ?: pricingConfig.originalPriceInr).coerceIn(1, 9999),
                    durationDays = (durationDays.toIntOrNull() ?: pricingConfig.durationDays).coerceIn(1, 365),
                    freePageLimit = (freeLimit.toIntOrNull() ?: pricingConfig.freePageLimit).coerceIn(1, 1000),
                    premiumPageLimit = (premLimit.toIntOrNull() ?: pricingConfig.premiumPageLimit).coerceIn(1, 2000),
                    supportEmail = supportEmail.trim().ifBlank { pricingConfig.supportEmail },
                    customQrBase64 = customQrBase64
                )
                onSave(updated)
            },
            enabled = !isBusy && !isProcessingQr && upiId.trim().length >= 3,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("admin_save_config_btn"),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Saving Live Config…")
            } else {
                Icon(Icons.Filled.Save, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save Live Pricing & QR", fontWeight = FontWeight.Bold)
            }
        }
    }
}
