package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ConvertedPdfEntity
import com.example.data.UserPreferencesRepository
import com.example.data.UserSettings
import com.example.engine.PdfActionHelper
import com.example.firebase.DEFAULT_FREE_CONVERSIONS
import com.example.firebase.GoogleAuthHelper
import com.example.firebase.GoogleAuthResult
import com.example.firebase.authStateFlow
import com.example.firebase.isVerifiedAdmin
import com.example.model.LayoutPreset
import com.example.model.ThemeMode
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyFilesScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.PremiumPaywallSheet
import com.example.ui.screens.PrintStudioScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.SmartPrintableTheme
import com.example.viewmodel.SmartPrintableViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch
import java.io.File

private const val ROUTE_HOME = "home"
private const val ROUTE_FILES = "files"
private const val ROUTE_PROFILE = "profile"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_STUDIO = "studio"
private const val ROUTE_VIEWER = "viewer"
private const val ROUTE_ADMIN = "admin"

class MainActivity : ComponentActivity() {

    private var incomingPdfUriState = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        extractIncomingPdfUri(intent)?.let { incomingPdfUriState.value = it }

        setContent {
            val prefsRepo = remember { UserPreferencesRepository(applicationContext) }
            val settings by prefsRepo.settingsFlow.collectAsStateWithLifecycle(initialValue = UserSettings())
            val useDarkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
            }

            val currentUser by remember { Firebase.auth.authStateFlow() }
                .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

            var isSigningIn by remember { mutableStateOf(false) }
            var authError by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                GoogleAuthHelper.attemptAutoSignIn(this@MainActivity)
            }

            SmartPrintableTheme(darkTheme = useDarkTheme) {
                val signedInUser = currentUser
                if (signedInUser == null) {
                    AuthScreen(
                        isSigningIn = isSigningIn,
                        errorMessage = authError,
                        onGoogleSignInClick = {
                            if (isSigningIn) return@AuthScreen
                            scope.launch {
                                isSigningIn = true
                                authError = null
                                when (val res = GoogleAuthHelper.signInWithGoogle(this@MainActivity)) {
                                    is GoogleAuthResult.Success -> authError = null
                                    is GoogleAuthResult.Cancelled -> authError = null
                                    is GoogleAuthResult.Error -> authError = res.message
                                }
                                isSigningIn = false
                            }
                        },
                        onDismissError = { authError = null }
                    )
                } else {
                    key(signedInUser.uid) {
                        val isAdmin = signedInUser.isVerifiedAdmin()
                        val viewModel: SmartPrintableViewModel = viewModel(
                            key = signedInUser.uid,
                            factory = SmartPrintableViewModel.factory(
                                context = applicationContext,
                                userId = signedInUser.uid,
                                email = signedInUser.email.orEmpty(),
                                displayName = signedInUser.displayName.orEmpty(),
                                isAdmin = isAdmin
                            )
                        )
                        SmartPrintableApp(
                            user = signedInUser,
                            viewModel = viewModel,
                            incomingPdfUri = incomingPdfUriState.value,
                            onConsumeIncomingUri = { incomingPdfUriState.value = null },
                            onSignOut = {
                                scope.launch {
                                    GoogleAuthHelper.signOut(applicationContext)
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractIncomingPdfUri(intent)?.let { incomingPdfUriState.value = it }
    }

    private fun extractIncomingPdfUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
    }
}

@Composable
private fun SmartPrintableApp(
    user: FirebaseUser,
    viewModel: SmartPrintableViewModel,
    incomingPdfUri: Uri?,
    onConsumeIncomingUri: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val convertedFiles by viewModel.convertedFiles.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val cloudState by viewModel.cloudState.collectAsStateWithLifecycle()
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val viewerState by viewModel.viewerState.collectAsStateWithLifecycle()

    var pendingPreset by remember { mutableStateOf<LayoutPreset?>(null) }
    var isAddingMorePdfsInWizard by remember { mutableStateOf(false) }
    var pendingSaveCopyEntity by remember { mutableStateOf<ConvertedPdfEntity?>(null) }

    LaunchedEffect(cloudState.bannerMessage) {
        val msg = cloudState.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBannerMessage()
        }
    }

    // Zero-permission Android Storage Access Framework Multi-PDF Picker
    val multiPdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val addingMore = isAddingMorePdfsInWizard
        val preset = pendingPreset
        isAddingMorePdfsInWizard = false
        pendingPreset = null

        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            if (addingMore) {
                viewModel.addPdfFilesToQueue(uris)
            } else {
                viewModel.startMultiPdfWizard(initialPreset = preset, initialUris = uris)
                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
            }
        }
    }

    // Zero-permission Android Photo Picker for multiple images -> printable PDF
    val imagesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 40)
    ) { uris ->
        val preset = pendingPreset
        pendingPreset = null
        if (uris.isNotEmpty()) {
            viewModel.openImagesBatch(uris, preset) {
                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
            }
        }
    }

    // Zero-permission SAF Save Copy launcher
    val saveCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val entity = pendingSaveCopyEntity
        pendingSaveCopyEntity = null
        if (destUri != null && entity != null) {
            scope.launch {
                val ok = PdfActionHelper.copyFileToSafUri(context, File(entity.filePath), destUri)
                snackbarHostState.showSnackbar(
                    if (ok) "Saved ${entity.title}.pdf to device!" else "Could not save copy."
                )
            }
        }
    }

    // Handle external PDFs shared or opened into Smart Printable
    LaunchedEffect(incomingPdfUri) {
        if (incomingPdfUri != null) {
            onConsumeIncomingUri()
            if (cloudState.isAccountLoaded && !cloudState.hasConversionAccess) {
                viewModel.openPaywall()
            } else {
                viewModel.startMultiPdfWizard(initialPreset = null, initialUris = listOf(incomingPdfUri))
                navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
            }
        }
    }

    fun openMultiPdfWizard(preset: LayoutPreset?) {
        if (cloudState.isAccountLoaded && !cloudState.hasConversionAccess) {
            viewModel.openPaywall()
            return
        }
        viewModel.startMultiPdfWizard(initialPreset = preset, initialUris = emptyList())
        navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
    }

    fun launchAddMorePdfs() {
        isAddingMorePdfsInWizard = true
        multiPdfPickerLauncher.launch(arrayOf("application/pdf"))
    }

    fun launchImagesPicker(preset: LayoutPreset?) {
        if (cloudState.isAccountLoaded && !cloudState.hasConversionAccess) {
            viewModel.openPaywall()
            return
        }
        pendingPreset = preset
        imagesPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun launchSampleLecture(preset: LayoutPreset?) {
        viewModel.openSampleLecture(preset) {
            navController.navigate(ROUTE_STUDIO) { launchSingleTop = true }
        }
    }

    fun launchSaveCopy(entity: ConvertedPdfEntity) {
        pendingSaveCopyEntity = entity
        saveCopyLauncher.launch("${entity.title}.pdf")
    }

    fun openViewer(entity: ConvertedPdfEntity) {
        viewModel.openInViewer(entity)
        navController.navigate(ROUTE_VIEWER) { launchSingleTop = true }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in setOf(ROUTE_HOME, ROUTE_FILES, ROUTE_PROFILE, ROUTE_SETTINGS)
    val totalSavedBytes = remember(convertedFiles) { convertedFiles.sumOf { it.fileSizeBytes } }

    // Navigate between bottom-bar tabs while keeping true previous-screen back history
    fun navigateToTab(route: String) {
        if (currentRoute == route) return
        if (navController.previousBackStackEntry?.destination?.route == route) {
            navController.popBackStack()
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    val navItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = MaterialTheme.colorScheme.primary,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    NavigationBarItem(
                        selected = currentRoute == ROUTE_HOME,
                        onClick = { navigateToTab(ROUTE_HOME) },
                        icon = {
                            Icon(
                                if (currentRoute == ROUTE_HOME) Icons.Filled.Home else Icons.Outlined.Home,
                                contentDescription = "Home"
                            )
                        },
                        label = { Text("Home") },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_home")
                    )
                    NavigationBarItem(
                        selected = currentRoute == ROUTE_FILES,
                        onClick = { navigateToTab(ROUTE_FILES) },
                        icon = {
                            Icon(
                                if (currentRoute == ROUTE_FILES) Icons.Filled.Folder else Icons.Outlined.Folder,
                                contentDescription = "My Files"
                            )
                        },
                        label = { Text("My Files") },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_files")
                    )
                    NavigationBarItem(
                        selected = currentRoute == ROUTE_PROFILE,
                        onClick = { navigateToTab(ROUTE_PROFILE) },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (viewModel.isAdmin && cloudState.pendingAdminCount > 0) {
                                        Badge { Text("${cloudState.pendingAdminCount}") }
                                    }
                                }
                            ) {
                                Icon(
                                    if (currentRoute == ROUTE_PROFILE) Icons.Filled.Person else Icons.Outlined.Person,
                                    contentDescription = "Profile & Plan"
                                )
                            }
                        },
                        label = { Text("Profile") },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_profile")
                    )
                    NavigationBarItem(
                        selected = currentRoute == ROUTE_SETTINGS,
                        onClick = { navigateToTab(ROUTE_SETTINGS) },
                        icon = {
                            Icon(
                                if (currentRoute == ROUTE_SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                contentDescription = "Settings"
                            )
                        },
                        label = { Text("Settings") },
                        colors = navItemColors,
                        modifier = Modifier.testTag("nav_settings")
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_HOME,
            modifier = Modifier.fillMaxSize()
        ) {
            composable(ROUTE_HOME) {
                HomeScreen(
                    recentFiles = convertedFiles,
                    account = cloudState.account,
                    effectiveFreeConversionsLeft = cloudState.effectiveFreeConversionsLeft,
                    isDeviceTrialExhausted = cloudState.isDeviceFreeTrialExhausted,
                    pricingConfig = cloudState.pricingConfig,
                    latestPayment = cloudState.latestPayment,
                    onOpenPaywall = viewModel::openPaywall,
                    onImportPdf = { openMultiPdfWizard(it) },
                    onImportImages = { launchImagesPicker(it) },
                    onTrySampleLecture = { launchSampleLecture(it) },
                    onOpenFile = { openViewer(it) },
                    onPrintFile = { PdfActionHelper.printPdfFile(context, File(it.filePath), it.title) },
                    onShareFile = { PdfActionHelper.sharePdfFile(context, File(it.filePath), it.title) },
                    onSaveCopyFile = { launchSaveCopy(it) },
                    onViewAllFiles = { navigateToTab(ROUTE_FILES) },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            composable(ROUTE_FILES) {
                MyFilesScreen(
                    files = convertedFiles,
                    onOpenFile = { openViewer(it) },
                    onPrintFile = { PdfActionHelper.printPdfFile(context, File(it.filePath), it.title) },
                    onShareFile = { PdfActionHelper.sharePdfFile(context, File(it.filePath), it.title) },
                    onSaveCopyFile = { launchSaveCopy(it) },
                    onRenameFile = { id, newTitle -> viewModel.renameConvertedFile(id, newTitle) },
                    onDeleteFile = { entity ->
                        viewModel.deleteConvertedFile(entity)
                        scope.launch { snackbarHostState.showSnackbar("Deleted ${entity.title}.pdf") }
                    },
                    onImportPdf = { openMultiPdfWizard(null) },
                    onTrySample = { launchSampleLecture(null) },
                    modifier = Modifier.padding(innerPadding)
                )
            }

            composable(ROUTE_PROFILE) {
                ProfileScreen(
                    userEmail = user.email.orEmpty(),
                    userName = user.displayName.orEmpty(),
                    isAdmin = viewModel.isAdmin,
                    pendingAdminRequestsCount = cloudState.pendingAdminCount,
                    account = cloudState.account,
                    effectiveFreeConversionsLeft = cloudState.effectiveFreeConversionsLeft,
                    isDeviceTrialExhausted = cloudState.isDeviceFreeTrialExhausted,
                    pricingConfig = cloudState.pricingConfig,
                    latestPayment = cloudState.latestPayment,
                    onOpenPaywall = viewModel::openPaywall,
                    onOpenAdminPanel = {
                        if (viewModel.isAdmin) {
                            navController.navigate(ROUTE_ADMIN) { launchSingleTop = true }
                        }
                    },
                    onSignOut = onSignOut,
                    modifier = Modifier.padding(innerPadding)
                )
            }

            composable(ROUTE_SETTINGS) {
                SettingsScreen(
                    settings = settings,
                    savedFilesCount = convertedFiles.size,
                    savedFilesBytes = totalSavedBytes,
                    pricingConfig = cloudState.pricingConfig,
                    userEmail = user.email.orEmpty(),
                    onSetThemeMode = viewModel::setThemeMode,
                    onClearCache = viewModel::clearPreviewCache,
                    modifier = Modifier.padding(innerPadding)
                )
            }

            composable(ROUTE_STUDIO) {
                val quotaLabel = when {
                    cloudState.hasActivePremium -> "Premium Active · Unlimited conversions (${cloudState.account?.remainingPremiumDays ?: 0} days left)"
                    cloudState.effectiveFreeConversionsLeft > 0 ->
                        "Uses 1 free conversion (${cloudState.effectiveFreeConversionsLeft} remaining)"
                    cloudState.isDeviceFreeTrialExhausted -> "Free trial already used on this device — Upgrade to continue"
                    else -> "Free conversions finished — Upgrade required to export"
                }
                PrintStudioScreen(
                    state = studioState,
                    onStepBackOrExit = {
                        if (!viewModel.stepBack()) {
                            navController.popBackStack()
                        }
                    },
                    onAddMorePdfs = { launchAddMorePdfs() },
                    onRemovePdf = viewModel::removePdfFromQueue,
                    onMovePdf = viewModel::movePdfInQueue,
                    onTrySample = { launchSampleLecture(studioState.pendingInitialPreset) },
                    onProceedToPickPages = viewModel::proceedToPickPages,
                    onGoToStep = viewModel::goToWizardStep,
                    onSelectPreset = viewModel::selectPreset,
                    onUpdateConfig = viewModel::updateConfig,
                    onToggleOriginalCompare = viewModel::toggleOriginalCompare,
                    onChangeSheetIndex = viewModel::setSheetIndex,
                    onTogglePageIncluded = viewModel::togglePageIncluded,
                    onInsertBlankAfter = viewModel::insertBlankNotePageAfter,
                    onRemoveBlankPage = viewModel::removeBlankNotePage,
                    onSelectAllPages = viewModel::selectAllPages,
                    onInvertPageSelection = viewModel::invertPageSelection,
                    onKeepOddPages = { viewModel.keepOnlyOddOrEven(keepOdd = true) },
                    onKeepEvenPages = { viewModel.keepOnlyOddOrEven(keepOdd = false) },
                    onApplyPageRange = viewModel::applyPageRange,
                    onMovePage = viewModel::movePage,
                    quotaInfoLabel = quotaLabel,
                    onExportPdf = viewModel::exportPrintablePdf,
                    onOpenPdf = { exported ->
                        viewModel.dismissExportSuccess()
                        openViewer(exported)
                    },
                    onShareWhatsApp = { exported ->
                        PdfActionHelper.sharePdfToWhatsApp(context, File(exported.filePath), exported.title)
                    },
                    onSharePdf = { exported ->
                        PdfActionHelper.sharePdfFile(context, File(exported.filePath), exported.title)
                    },
                    onDismissExportSheet = viewModel::dismissExportSuccess,
                    onBackToHome = {
                        viewModel.dismissExportSuccess()
                        navController.navigate(ROUTE_HOME) {
                            popUpTo(ROUTE_HOME) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onClearError = viewModel::clearError
                )
            }

            composable(ROUTE_VIEWER) {
                PdfViewerScreen(
                    state = viewerState,
                    onBack = { navController.popBackStack() },
                    onChangePage = viewModel::setViewerPage,
                    onPrint = { PdfActionHelper.printPdfFile(context, File(it.filePath), it.title) },
                    onShare = { PdfActionHelper.sharePdfFile(context, File(it.filePath), it.title) },
                    onSaveCopy = { launchSaveCopy(it) }
                )
            }

            composable(ROUTE_ADMIN) {
                if (viewModel.isAdmin) {
                    AdminPanelScreen(
                        allRequests = cloudState.allAdminRequests,
                        allUsers = cloudState.allAdminUsers,
                        pricingConfig = cloudState.pricingConfig,
                        isActionBusy = cloudState.isAdminActionBusy,
                        onApproveRequest = viewModel::adminApprovePayment,
                        onRejectRequest = viewModel::adminRejectPayment,
                        onSavePricingConfig = viewModel::adminSavePricingConfig,
                        onBack = { navController.popBackStack() }
                    )
                } else {
                    LaunchedEffect(Unit) { navController.popBackStack() }
                }
            }
        }
    }

    if (cloudState.showPaywall) {
        PremiumPaywallSheet(
            account = cloudState.account,
            isDeviceTrialExhausted = cloudState.isDeviceFreeTrialExhausted,
            pricingConfig = cloudState.pricingConfig,
            latestPayment = cloudState.latestPayment,
            isSubmitting = cloudState.isSubmittingPayment,
            errorMessage = cloudState.paywallError,
            onSubmitScreenshot = viewModel::submitPaymentScreenshot,
            onDismiss = viewModel::dismissPaywall
        )
    }
}
