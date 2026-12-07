package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AppDatabase
import com.example.data.ConvertedPdfEntity
import com.example.data.PdfHistoryRepository
import com.example.data.UserPreferencesRepository
import com.example.data.UserSettings
import com.example.engine.PdfConversionEngine
import com.example.engine.SampleLectureGenerator
import com.example.firebase.AppPricingConfig
import com.example.firebase.DEFAULT_FREE_CONVERSIONS
import com.example.firebase.DeviceFingerprintHelper
import com.example.firebase.DeviceQuotaRecord
import com.example.firebase.PaymentRequest
import com.example.firebase.QuotaExceededException
import com.example.firebase.SmartPrintableCloudRepository
import com.example.firebase.UserAccount
import com.example.firebase.computeEffectiveFreeConversionsLeft
import com.example.model.CleanMode
import com.example.model.ColorMode
import com.example.model.ExportDpi
import com.example.model.LayoutPreset
import com.example.model.PaperSize
import com.example.model.PdfSourceFile
import com.example.model.PrintConfig
import com.example.model.SourceDocument
import com.example.model.SourcePageItem
import com.example.model.ThemeMode
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class WizardStep(val stepNumber: Int, val title: String) {
    SELECT_PDFS(1, "Select PDFs"),
    PICK_PAGES(2, "Add or Remove Pages"),
    CHOOSE_LAYOUT(3, "Choose Layout"),
    OUTPUT_PREVIEW(4, "Output Preview")
}

data class CloudAccountState(
    val account: UserAccount? = null,
    val deviceQuota: DeviceQuotaRecord? = null,
    val pricingConfig: AppPricingConfig = AppPricingConfig(),
    val userPayments: List<PaymentRequest> = emptyList(),
    val allAdminRequests: List<PaymentRequest> = emptyList(),
    val allAdminUsers: List<UserAccount> = emptyList(),
    val isAccountLoaded: Boolean = false,
    val isSubmittingPayment: Boolean = false,
    val isAdminActionBusy: Boolean = false,
    val showPaywall: Boolean = false,
    val paywallError: String? = null,
    val bannerMessage: String? = null
) {
    val latestPayment: PaymentRequest?
        get() = userPayments.firstOrNull()

    val hasActivePremium: Boolean
        get() = account?.hasActivePremium == true

    val effectiveFreeConversionsLeft: Int
        get() {
            val accLeft = account?.freeConversionsLeft ?: DEFAULT_FREE_CONVERSIONS
            val devUsed = deviceQuota?.freeConversionsUsed ?: 0
            return computeEffectiveFreeConversionsLeft(accLeft, devUsed)
        }

    val isDeviceFreeTrialExhausted: Boolean
        get() = !hasActivePremium && (deviceQuota?.freeConversionsUsed ?: 0) >= DEFAULT_FREE_CONVERSIONS

    val hasConversionAccess: Boolean
        get() = hasActivePremium || effectiveFreeConversionsLeft > 0

    val activePageLimit: Int
        get() = if (hasActivePremium) pricingConfig.premiumPageLimit else pricingConfig.freePageLimit

    val pendingAdminCount: Int
        get() = allAdminRequests.count { it.status == "pending" }
}

data class StudioUiState(
    val wizardStep: WizardStep = WizardStep.SELECT_PDFS,
    val selectedPdfFiles: List<PdfSourceFile> = emptyList(),
    val pdfCoverThumbs: Map<String, Bitmap> = emptyMap(),
    val pendingInitialPreset: LayoutPreset? = null,
    val source: SourceDocument? = null,
    val pages: List<SourcePageItem> = emptyList(),
    val config: PrintConfig = PrintConfig(),
    val isLoadingDocument: Boolean = false,
    val isRenderingPreview: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val currentSheetIndex: Int = 0,
    val showOriginalCompare: Boolean = false,
    val detectedDarkBoard: Boolean = false,
    val exportProgress: Float? = null,
    val exportStatusText: String = "",
    val lastExportedEntity: ConvertedPdfEntity? = null,
    val errorMessage: String? = null,
    val pageThumbnails: Map<Int, Bitmap> = emptyMap()
) {
    val includedPages: List<SourcePageItem>
        get() = pages.filter { it.isIncluded }

    val removedCount: Int
        get() = pages.count { !it.isIncluded && !it.isBlankNote }

    val blankCount: Int
        get() = pages.count { it.isBlankNote && it.isIncluded }

    val totalQueuedPages: Int
        get() = selectedPdfFiles.sumOf { it.pageCount }

    val totalOutputSheets: Int
        get() = config.calculateOutputSheetCount(includedPages.size)

    val paperSavedPercent: Int
        get() = config.calculatePaperSavedPercent(includedPages.size)
}

data class ViewerUiState(
    val entity: ConvertedPdfEntity? = null,
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val pageBitmap: Bitmap? = null,
    val isLoading: Boolean = false
)

class SmartPrintableViewModel(
    private val appContext: Context,
    private val cloudRepo: SmartPrintableCloudRepository,
    private val currentUserId: String,
    private val currentUserEmail: String,
    private val currentUserDisplayName: String,
    val isAdmin: Boolean
) : ViewModel() {

    companion object {
        fun factory(
            context: Context,
            userId: String,
            email: String,
            displayName: String,
            isAdmin: Boolean
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val appCtx = context.applicationContext
                SmartPrintableViewModel(
                    appContext = appCtx,
                    cloudRepo = SmartPrintableCloudRepository.create(appCtx),
                    currentUserId = userId,
                    currentUserEmail = email,
                    currentUserDisplayName = displayName,
                    isAdmin = isAdmin
                )
            }
        }
    }

    private val database = AppDatabase.getInstance(appContext)
    private val historyRepo = PdfHistoryRepository(database.convertedPdfDao())
    private val prefsRepo = UserPreferencesRepository(appContext)
    private val engine = PdfConversionEngine(appContext)
    private val deviceHash: String = DeviceFingerprintHelper.getDeviceHash(appContext)

    val convertedFiles: StateFlow<List<ConvertedPdfEntity>> = historyRepo.allConvertedPdfs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userSettings: StateFlow<UserSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _cloudState = MutableStateFlow(CloudAccountState())
    val cloudState: StateFlow<CloudAccountState> = _cloudState.asStateFlow()

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    private val _viewerState = MutableStateFlow(ViewerUiState())
    val viewerState: StateFlow<ViewerUiState> = _viewerState.asStateFlow()

    private var previewJob: Job? = null
    private var thumbnailsJob: Job? = null
    private var nextBlankPageId = -1

    init {
        bootstrapCloudAccount()
    }

    private fun bootstrapCloudAccount() {
        viewModelScope.launch {
            try {
                cloudRepo.ensureUserAccount(
                    uid = currentUserId,
                    email = currentUserEmail,
                    displayName = currentUserDisplayName
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cloudState.update {
                    it.copy(bannerMessage = "Offline or cloud sync pending: ${e.localizedMessage ?: "Check connection"}")
                }
            }
        }

        viewModelScope.launch {
            cloudRepo.observeUserAccount(currentUserId)
                .catch { cause ->
                    if (cause is CancellationException) throw cause
                    val msg = if (cause is FirebaseFirestoreException) {
                        "Account sync error (${cause.code.name})"
                    } else {
                        cause.localizedMessage ?: "Account sync failed"
                    }
                    _cloudState.update { it.copy(bannerMessage = msg, isAccountLoaded = true) }
                }
                .collect { account ->
                    _cloudState.update { it.copy(account = account, isAccountLoaded = true) }
                }
        }

        viewModelScope.launch {
            cloudRepo.observeDeviceQuota(deviceHash)
                .catch { cause -> if (cause is CancellationException) throw cause }
                .collect { dq -> _cloudState.update { it.copy(deviceQuota = dq) } }
        }

        viewModelScope.launch {
            cloudRepo.observePricingConfig()
                .catch { cause -> if (cause is CancellationException) throw cause }
                .collect { cfg -> _cloudState.update { it.copy(pricingConfig = cfg) } }
        }

        viewModelScope.launch {
            cloudRepo.observeUserPayments(currentUserId)
                .catch { cause -> if (cause is CancellationException) throw cause }
                .collect { payments -> _cloudState.update { it.copy(userPayments = payments) } }
        }

        if (isAdmin) {
            viewModelScope.launch {
                cloudRepo.observeAllPaymentRequests()
                    .catch { cause -> if (cause is CancellationException) throw cause }
                    .collect { allReqs -> _cloudState.update { it.copy(allAdminRequests = allReqs) } }
            }
            viewModelScope.launch {
                cloudRepo.observeAllUsers()
                    .catch { cause -> if (cause is CancellationException) throw cause }
                    .collect { users -> _cloudState.update { it.copy(allAdminUsers = users) } }
            }
        }
    }

    // --- Paywall & Cloud Actions ---
    fun openPaywall() {
        _cloudState.update { it.copy(showPaywall = true, paywallError = null) }
    }

    fun dismissPaywall() {
        _cloudState.update { it.copy(showPaywall = false, paywallError = null) }
    }

    fun clearBannerMessage() {
        _cloudState.update { it.copy(bannerMessage = null) }
    }

    fun submitPaymentScreenshot(proofBase64: String) {
        val current = _cloudState.value
        if (current.latestPayment?.status == "pending") {
            _cloudState.update { it.copy(paywallError = "You already have a payment screenshot under review.") }
            return
        }
        viewModelScope.launch {
            _cloudState.update { it.copy(isSubmittingPayment = true, paywallError = null) }
            try {
                cloudRepo.submitPaymentScreenshot(
                    uid = currentUserId,
                    email = currentUserEmail,
                    displayName = currentUserDisplayName,
                    amountInr = current.pricingConfig.priceInr,
                    durationDays = current.pricingConfig.durationDays,
                    proofImageBase64 = proofBase64
                )
                _cloudState.update {
                    it.copy(
                        isSubmittingPayment = false,
                        paywallError = null,
                        bannerMessage = "Payment screenshot submitted! Admin will review & activate your Premium within 24 hours."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cloudState.update {
                    it.copy(
                        isSubmittingPayment = false,
                        paywallError = e.localizedMessage ?: "Failed to upload screenshot. Please check internet connection."
                    )
                }
            }
        }
    }

    fun adminApprovePayment(request: PaymentRequest) {
        if (!isAdmin) return
        viewModelScope.launch {
            _cloudState.update { it.copy(isAdminActionBusy = true) }
            try {
                cloudRepo.adminApprovePayment(request)
                _cloudState.update {
                    it.copy(
                        isAdminActionBusy = false,
                        bannerMessage = "Approved ${request.userName}'s ₹${request.amountInr} payment (+${request.durationDays} days Premium)"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cloudState.update {
                    it.copy(
                        isAdminActionBusy = false,
                        bannerMessage = "Approval failed: ${e.localizedMessage ?: "Error"}"
                    )
                }
            }
        }
    }

    fun adminRejectPayment(requestId: String, reason: String) {
        if (!isAdmin) return
        viewModelScope.launch {
            _cloudState.update { it.copy(isAdminActionBusy = true) }
            try {
                cloudRepo.adminRejectPayment(requestId, reason)
                _cloudState.update {
                    it.copy(
                        isAdminActionBusy = false,
                        bannerMessage = "Payment rejected with feedback."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cloudState.update {
                    it.copy(
                        isAdminActionBusy = false,
                        bannerMessage = "Rejection failed: ${e.localizedMessage ?: "Error"}"
                    )
                }
            }
        }
    }

    fun adminSavePricingConfig(config: AppPricingConfig) {
        if (!isAdmin) return
        viewModelScope.launch {
            _cloudState.update { it.copy(isAdminActionBusy = true) }
            try {
                cloudRepo.adminUpdatePricingConfig(config)
                _cloudState.update {
                    it.copy(
                        isAdminActionBusy = false,
                        bannerMessage = "Live pricing & UPI QR saved for all users!"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _cloudState.update {
                    it.copy(
                        isAdminActionBusy = false,
                        bannerMessage = "Could not save pricing: ${e.localizedMessage ?: "Error"}"
                    )
                }
            }
        }
    }

    // --- Step 1: Multi-PDF Wizard Queue ---
    fun startMultiPdfWizard(initialPreset: LayoutPreset? = null, initialUris: List<Uri> = emptyList()) {
        clearThumbnails()
        nextBlankPageId = -1
        _studioState.value = StudioUiState(
            wizardStep = WizardStep.SELECT_PDFS,
            pendingInitialPreset = initialPreset
        )
        if (initialUris.isNotEmpty()) {
            addPdfFilesToQueue(initialUris)
        }
    }

    fun addPdfFilesToQueue(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _studioState.update { it.copy(isLoadingDocument = true, errorMessage = null) }
            val maxPages = _cloudState.value.activePageLimit
            val currentList = _studioState.value.selectedPdfFiles.toMutableList()
            val currentThumbs = _studioState.value.pdfCoverThumbs.toMutableMap()
            var runningPages = currentList.sumOf { it.pageCount }
            var limitHit = false
            var failedCount = 0

            for (uri in uris) {
                try {
                    val inspected = engine.inspectSinglePdfFile(uri)
                    if (runningPages + inspected.file.pageCount > maxPages) {
                        inspected.coverThumb?.recycle()
                        limitHit = true
                        break
                    }
                    currentList.add(inspected.file)
                    inspected.coverThumb?.let { currentThumbs[inspected.file.id] = it }
                    runningPages += inspected.file.pageCount
                } catch (_: Exception) {
                    failedCount++
                }
            }

            val errMsg = when {
                limitHit -> "Total pages exceeded your current limit ($maxPages pages). Upgrade to Premium for up to ${_cloudState.value.pricingConfig.premiumPageLimit} pages!"
                failedCount > 0 && currentList.isEmpty() -> "Could not open the selected PDF file. Please try another PDF."
                failedCount > 0 -> "$failedCount file(s) could not be read and were skipped."
                else -> null
            }

            _studioState.update {
                it.copy(
                    selectedPdfFiles = currentList,
                    pdfCoverThumbs = currentThumbs,
                    isLoadingDocument = false,
                    errorMessage = errMsg
                )
            }
            if (limitHit && !_cloudState.value.hasActivePremium) {
                openPaywall()
            }
        }
    }

    fun removePdfFromQueue(fileId: String) {
        _studioState.update { state ->
            state.copy(
                selectedPdfFiles = state.selectedPdfFiles.filterNot { it.id == fileId },
                pdfCoverThumbs = state.pdfCoverThumbs - fileId
            )
        }
    }

    fun movePdfInQueue(fileId: String, delta: Int) {
        _studioState.update { state ->
            val list = state.selectedPdfFiles.toMutableList()
            val pos = list.indexOfFirst { it.id == fileId }
            val target = pos + delta
            if (pos == -1 || target !in list.indices) return@update state
            val item = list.removeAt(pos)
            list.add(target, item)
            state.copy(selectedPdfFiles = list)
        }
    }

    fun proceedToPickPages() {
        val files = _studioState.value.selectedPdfFiles
        if (files.isEmpty()) return
        val info = engine.buildMultiPdfDocument(files)
        val settings = userSettings.value
        val preset = _studioState.value.pendingInitialPreset ?: when {
            files.all { it.isPortraitDocument } -> LayoutPreset.BOOK_2_SPREAD
            else -> settings.defaultPreset
        }
        val smartClean = CleanMode.DEEP_CLEAN
        val initialConfig = PrintConfig(
            preset = preset,
            orientation = preset.defaultOrientation,
            paperSize = settings.defaultPaperSize,
            cleanMode = smartClean,
            colorMode = settings.defaultColorMode,
            showBorders = settings.defaultShowBorders,
            showPageNumbers = settings.defaultShowPageNumbers,
            exportDpi = settings.defaultExportDpi,
            headerTitle = ""
        )
        clearThumbnails()
        nextBlankPageId = -1
        _studioState.update {
            it.copy(
                wizardStep = WizardStep.PICK_PAGES,
                source = info.source,
                pages = info.pages,
                config = initialConfig,
                currentSheetIndex = 0,
                showOriginalCompare = false,
                detectedDarkBoard = info.isMostlyDarkBoard,
                lastExportedEntity = null,
                errorMessage = null
            )
        }
        loadPageThumbnailsAsync(info.source, info.pages)
    }

    fun openImagesBatch(
        uris: List<Uri>,
        initialPreset: LayoutPreset? = null,
        onLoaded: () -> Unit = {}
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _studioState.update {
                it.copy(
                    isLoadingDocument = true,
                    errorMessage = null,
                    lastExportedEntity = null,
                    pendingInitialPreset = initialPreset
                )
            }
            try {
                val info = engine.inspectImages(uris)
                val settings = userSettings.value
                val preset = initialPreset ?: when {
                    uris.size <= 2 -> LayoutPreset.SLIDES_2
                    uris.size <= 4 -> LayoutPreset.SLIDES_4
                    else -> settings.defaultPreset
                }
                val smartClean = CleanMode.DEEP_CLEAN
                val config = PrintConfig(
                    preset = preset,
                    orientation = preset.defaultOrientation,
                    paperSize = settings.defaultPaperSize,
                    cleanMode = smartClean,
                    colorMode = settings.defaultColorMode,
                    showBorders = settings.defaultShowBorders,
                    showPageNumbers = settings.defaultShowPageNumbers,
                    exportDpi = settings.defaultExportDpi
                )
                clearThumbnails()
                nextBlankPageId = -1
                _studioState.update {
                    it.copy(
                        wizardStep = WizardStep.PICK_PAGES,
                        selectedPdfFiles = emptyList(),
                        source = info.source,
                        pages = info.pages,
                        config = config,
                        isLoadingDocument = false,
                        currentSheetIndex = 0,
                        showOriginalCompare = false,
                        detectedDarkBoard = info.isMostlyDarkBoard,
                        lastExportedEntity = null,
                        errorMessage = null
                    )
                }
                onLoaded()
                loadPageThumbnailsAsync(info.source, info.pages)
            } catch (e: Exception) {
                _studioState.update {
                    it.copy(
                        isLoadingDocument = false,
                        errorMessage = "Could not load selected images: ${e.localizedMessage ?: "Error"}"
                    )
                }
            }
        }
    }

    fun openSampleLecture(
        initialPreset: LayoutPreset? = null,
        onLoaded: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _studioState.update { it.copy(isLoadingDocument = true, errorMessage = null) }
            try {
                val sampleUri = SampleLectureGenerator.getOrCreateSampleLectureUri(appContext)
                val inspected = engine.inspectSinglePdfFile(sampleUri)
                clearThumbnails()
                _studioState.value = StudioUiState(
                    wizardStep = WizardStep.SELECT_PDFS,
                    selectedPdfFiles = listOf(inspected.file),
                    pdfCoverThumbs = inspected.coverThumb?.let { mapOf(inspected.file.id to it) } ?: emptyMap(),
                    pendingInitialPreset = initialPreset
                )
                proceedToPickPages()
                onLoaded()
            } catch (e: Exception) {
                _studioState.update {
                    it.copy(
                        isLoadingDocument = false,
                        errorMessage = "Could not create sample lecture: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    // --- Wizard Navigation ---
    fun goToWizardStep(step: WizardStep) {
        _studioState.update { it.copy(wizardStep = step, currentSheetIndex = 0) }
        if (step == WizardStep.OUTPUT_PREVIEW) {
            triggerPreviewRender(immediate = true)
        }
    }

    fun stepBack(): Boolean {
        val state = _studioState.value
        val prev = when (state.wizardStep) {
            WizardStep.OUTPUT_PREVIEW -> WizardStep.CHOOSE_LAYOUT
            WizardStep.CHOOSE_LAYOUT -> WizardStep.PICK_PAGES
            WizardStep.PICK_PAGES -> if (state.selectedPdfFiles.isNotEmpty()) WizardStep.SELECT_PDFS else null
            WizardStep.SELECT_PDFS -> null
        }
        return if (prev != null) {
            _studioState.update { it.copy(wizardStep = prev) }
            true
        } else {
            false
        }
    }

    // --- Layout & Print Config ---
    fun updateConfig(transform: (PrintConfig) -> PrintConfig) {
        _studioState.update { state ->
            val updated = transform(state.config)
            val maxSheet = (updated.calculateOutputSheetCount(state.includedPages.size) - 1).coerceAtLeast(0)
            state.copy(
                config = updated,
                currentSheetIndex = state.currentSheetIndex.coerceAtMost(maxSheet)
            )
        }
        if (_studioState.value.wizardStep == WizardStep.OUTPUT_PREVIEW) {
            triggerPreviewRender(immediate = false)
        }
    }

    fun selectPreset(preset: LayoutPreset) {
        updateConfig { cfg ->
            cfg.copy(
                preset = preset,
                orientation = preset.defaultOrientation
            )
        }
    }

    fun toggleOriginalCompare() {
        _studioState.update { it.copy(showOriginalCompare = !it.showOriginalCompare) }
        triggerPreviewRender(immediate = true)
    }

    fun setSheetIndex(newIndex: Int) {
        _studioState.update { state ->
            val maxIdx = (state.totalOutputSheets - 1).coerceAtLeast(0)
            state.copy(currentSheetIndex = newIndex.coerceIn(0, maxIdx))
        }
        triggerPreviewRender(immediate = true)
    }

    // --- Step 2: Page Operations ---
    fun togglePageIncluded(originalIndex: Int) {
        _studioState.update { state ->
            val target = state.pages.find { it.originalIndex == originalIndex } ?: return@update state
            if (target.isIncluded && state.includedPages.size <= 1) return@update state
            val updatedPages = state.pages.map { page ->
                if (page.originalIndex == originalIndex) page.copy(isIncluded = !page.isIncluded) else page
            }
            val newTotalSheets = state.config.calculateOutputSheetCount(updatedPages.count { it.isIncluded })
            state.copy(
                pages = updatedPages,
                currentSheetIndex = state.currentSheetIndex.coerceAtMost((newTotalSheets - 1).coerceAtLeast(0))
            )
        }
        if (_studioState.value.wizardStep == WizardStep.OUTPUT_PREVIEW) {
            triggerPreviewRender(immediate = true)
        }
    }

    fun insertBlankNotePageAfter(afterOriginalIndex: Int? = null) {
        val blankId = nextBlankPageId--
        _studioState.update { state ->
            val blankItem = SourcePageItem(
                originalIndex = blankId,
                isIncluded = true,
                aspectRatio = 16f / 9f,
                isBlankNote = true
            )
            val list = state.pages.toMutableList()
            val pos = afterOriginalIndex?.let { target -> list.indexOfFirst { it.originalIndex == target } } ?: -1
            if (pos in list.indices) {
                list.add(pos + 1, blankItem)
            } else {
                list.add(blankItem)
            }
            state.copy(pages = list)
        }
        if (_studioState.value.wizardStep == WizardStep.OUTPUT_PREVIEW) {
            triggerPreviewRender(immediate = true)
        }
    }

    fun removeBlankNotePage(originalIndex: Int) {
        _studioState.update { state ->
            val remaining = state.pages.filterNot { it.originalIndex == originalIndex && it.isBlankNote }
            if (remaining.none { it.isIncluded }) return@update state
            state.copy(pages = remaining)
        }
    }

    fun selectAllPages() {
        _studioState.update { state ->
            state.copy(pages = state.pages.map { it.copy(isIncluded = true) }, currentSheetIndex = 0)
        }
    }

    fun invertPageSelection() {
        _studioState.update { state ->
            val inverted = state.pages.map { it.copy(isIncluded = !it.isIncluded) }
            if (inverted.none { it.isIncluded }) return@update state
            state.copy(pages = inverted, currentSheetIndex = 0)
        }
    }

    fun keepOnlyOddOrEven(keepOdd: Boolean) {
        _studioState.update { state ->
            val filtered = state.pages.mapIndexed { idx, item ->
                val oneBased = idx + 1
                item.copy(isIncluded = if (keepOdd) oneBased % 2 == 1 else oneBased % 2 == 0)
            }
            if (filtered.none { it.isIncluded }) return@update state
            state.copy(pages = filtered, currentSheetIndex = 0)
        }
    }

    fun applyPageRange(rangeInput: String): Boolean {
        val pages = _studioState.value.pages
        if (pages.isEmpty()) return false
        val selectedIndices = mutableSetOf<Int>()
        val parts = rangeInput.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        for (part in parts) {
            if ("-" in part) {
                val bounds = part.split("-").mapNotNull { it.trim().toIntOrNull() }
                if (bounds.size == 2) {
                    val start = bounds[0].coerceIn(1, pages.size)
                    val end = bounds[1].coerceIn(1, pages.size)
                    for (n in minOf(start, end)..maxOf(start, end)) {
                        selectedIndices.add(n - 1)
                    }
                }
            } else {
                part.toIntOrNull()?.let { n ->
                    if (n in 1..pages.size) selectedIndices.add(n - 1)
                }
            }
        }
        if (selectedIndices.isEmpty()) return false
        _studioState.update { state ->
            state.copy(
                pages = state.pages.mapIndexed { idx, item -> item.copy(isIncluded = idx in selectedIndices) },
                currentSheetIndex = 0
            )
        }
        return true
    }

    fun movePage(originalIndex: Int, delta: Int) {
        _studioState.update { state ->
            val list = state.pages.toMutableList()
            val pos = list.indexOfFirst { it.originalIndex == originalIndex }
            val targetPos = pos + delta
            if (pos == -1 || targetPos !in list.indices) return@update state
            val item = list.removeAt(pos)
            list.add(targetPos, item)
            state.copy(pages = list)
        }
    }

    // --- Server-Gated PDF Export ---
    fun exportPrintablePdf(customFileName: String) {
        val state = _studioState.value
        val source = state.source ?: return
        val included = state.includedPages
        if (included.isEmpty()) return

        val cloud = _cloudState.value
        if (included.size > cloud.activePageLimit) {
            _studioState.update {
                it.copy(errorMessage = "Page limit (${cloud.activePageLimit}) exceeded. Upgrade to Premium for up to ${cloud.pricingConfig.premiumPageLimit} pages!")
            }
            if (!cloud.hasActivePremium) openPaywall()
            return
        }

        viewModelScope.launch {
            _studioState.update {
                it.copy(
                    exportProgress = 0.04f,
                    exportStatusText = "Verifying account quota…",
                    errorMessage = null
                )
            }
            try {
                cloudRepo.consumeConversionCredit(currentUserId, deviceHash)

                _studioState.update {
                    it.copy(
                        exportProgress = 0.08f,
                        exportStatusText = "Preparing ${included.size} slides…"
                    )
                }

                val result = engine.exportPrintablePdf(
                    source = source,
                    includedPages = included,
                    config = state.config,
                    outputTitle = customFileName.ifBlank { "${source.displayName}_Printable" }
                ) { cur, total, msg ->
                    val fraction = (cur.toFloat() / total.coerceAtLeast(1).toFloat()).coerceIn(0.10f, 0.98f)
                    _studioState.update {
                        it.copy(exportProgress = fraction, exportStatusText = msg)
                    }
                }

                val entity = ConvertedPdfEntity(
                    title = result.title,
                    filePath = result.pdfFile.absolutePath,
                    thumbnailPath = result.thumbnailFile?.absolutePath,
                    sourcePageCount = result.sourcePageCount,
                    outputSheetCount = result.outputSheetCount,
                    layoutLabel = state.config.preset.title,
                    cleanModeLabel = state.config.cleanMode.title,
                    colorModeLabel = state.config.colorMode.title,
                    fileSizeBytes = result.fileSizeBytes,
                    paperSavedPercent = result.paperSavedPercent,
                    inkSavedPercent = result.inkSavedPercent
                )
                val insertedId = historyRepo.insert(entity)
                val savedEntity = entity.copy(id = insertedId)

                _studioState.update {
                    it.copy(
                        exportProgress = null,
                        exportStatusText = "",
                        lastExportedEntity = savedEntity
                    )
                }
            } catch (e: QuotaExceededException) {
                _studioState.update { it.copy(exportProgress = null, exportStatusText = "") }
                _cloudState.update { it.copy(bannerMessage = e.message) }
                openPaywall()
            } catch (e: FirebaseFirestoreException) {
                _studioState.update {
                    it.copy(
                        exportProgress = null,
                        exportStatusText = "",
                        errorMessage = if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            "Free conversions finished or Premium expired. Please upgrade to continue."
                        } else {
                            "Please connect to the internet to verify your account before exporting."
                        }
                    )
                }
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) openPaywall()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _studioState.update {
                    it.copy(
                        exportProgress = null,
                        exportStatusText = "",
                        errorMessage = "Export failed: ${e.localizedMessage ?: "Please check internet connection or try lower DPI"}"
                    )
                }
            }
        }
    }

    fun dismissExportSuccess() {
        _studioState.update { it.copy(lastExportedEntity = null) }
    }

    fun clearError() {
        _studioState.update { it.copy(errorMessage = null) }
    }

    // --- Saved PDF Viewer ---
    fun openInViewer(entity: ConvertedPdfEntity) {
        _viewerState.value = ViewerUiState(entity = entity, currentPage = 0, totalPages = entity.outputSheetCount, isLoading = true)
        loadViewerPage(entity, 0)
    }

    fun setViewerPage(pageIndex: Int) {
        val entity = _viewerState.value.entity ?: return
        loadViewerPage(entity, pageIndex)
    }

    private fun loadViewerPage(entity: ConvertedPdfEntity, pageIndex: Int) {
        viewModelScope.launch {
            _viewerState.update { it.copy(isLoading = true) }
            val result = engine.renderSavedPdfPage(File(entity.filePath), pageIndex)
            _viewerState.update { prev ->
                if (result != null) {
                    prev.copy(
                        currentPage = pageIndex.coerceIn(0, (result.second - 1).coerceAtLeast(0)),
                        totalPages = result.second,
                        pageBitmap = result.first,
                        isLoading = false
                    )
                } else {
                    prev.copy(isLoading = false)
                }
            }
        }
    }

    // --- History Management ---
    fun renameConvertedFile(id: Long, newTitle: String) {
        viewModelScope.launch { historyRepo.rename(id, newTitle) }
    }

    fun deleteConvertedFile(entity: ConvertedPdfEntity) {
        viewModelScope.launch { historyRepo.delete(entity) }
    }

    // --- Settings & Storage ---
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setDefaultPaperSize(size: PaperSize) = viewModelScope.launch { prefsRepo.setDefaultPaperSize(size) }
    fun setDefaultExportDpi(dpi: ExportDpi) = viewModelScope.launch { prefsRepo.setDefaultExportDpi(dpi) }
    fun setDefaultCleanMode(mode: CleanMode) = viewModelScope.launch { prefsRepo.setDefaultCleanMode(mode) }
    fun setDefaultColorMode(mode: ColorMode) = viewModelScope.launch { prefsRepo.setDefaultColorMode(mode) }
    fun setDefaultPreset(preset: LayoutPreset) = viewModelScope.launch { prefsRepo.setDefaultPreset(preset) }
    fun setDefaultShowBorders(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDefaultShowBorders(enabled) }
    fun setDefaultShowPageNumbers(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDefaultShowPageNumbers(enabled) }

    fun clearPreviewCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                appContext.cacheDir.listFiles()?.forEach { file ->
                    runCatching { file.deleteRecursively() }
                }
            }
            _cloudState.update { it.copy(bannerMessage = "Temporary preview cache cleared.") }
        }
    }

    // --- Internal Preview & Thumbnails ---
    private fun triggerPreviewRender(immediate: Boolean) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            if (!immediate) delay(90L)
            val state = _studioState.value
            val source = state.source ?: return@launch
            val included = state.includedPages
            if (included.isEmpty()) return@launch

            _studioState.update { it.copy(isRenderingPreview = true) }
            val result = engine.renderPreviewSheet(
                source = source,
                includedPages = included,
                config = state.config,
                sheetIndex = state.currentSheetIndex,
                showOriginalUnprocessed = state.showOriginalCompare
            )
            if (result != null) {
                _studioState.update {
                    it.copy(
                        previewBitmap = result.first,
                        isRenderingPreview = false
                    )
                }
            } else {
                _studioState.update { it.copy(isRenderingPreview = false) }
            }
        }
    }

    private fun loadPageThumbnailsAsync(source: SourceDocument, pages: List<SourcePageItem>) {
        thumbnailsJob?.cancel()
        thumbnailsJob = viewModelScope.launch {
            val maxThumbPages = pages.size.coerceAtMost(90)
            for (i in 0 until maxThumbPages) {
                val page = pages[i]
                if (page.isBlankNote) continue
                val bmp = engine.renderRawPageBitmap(source, page, 240) ?: continue
                _studioState.update { state ->
                    state.copy(pageThumbnails = state.pageThumbnails + (page.originalIndex to bmp))
                }
            }
        }
    }

    private fun clearThumbnails() {
        thumbnailsJob?.cancel()
        _studioState.update { it.copy(pageThumbnails = emptyMap()) }
    }

    override fun onCleared() {
        super.onCleared()
        engine.closeActivePdf()
    }
}
