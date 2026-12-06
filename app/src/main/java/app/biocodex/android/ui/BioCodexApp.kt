package app.biocodex.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.biocodex.android.ui.auth.VaultLockScreen
import app.biocodex.android.ui.auth.VaultOnboardingScreen
import app.biocodex.android.ui.biomarkers.BiomarkerCompareScreen
import app.biocodex.android.ui.biomarkers.BiomarkerDetailScreen
import app.biocodex.android.ui.biomarkers.BiomarkersDirectoryScreen
import app.biocodex.android.ui.biomarkers.LabBatchEntryScreen
import app.biocodex.android.ui.dashboard.DashboardScreen
import app.biocodex.android.ui.history.HistoryScreen
import app.biocodex.android.ui.settings.GlobalSearchScreen
import app.biocodex.android.ui.settings.ProfileSwitcherSheet
import app.biocodex.android.ui.settings.SettingsScreen
import app.biocodex.android.ui.summary.SummaryExportScreen
import app.biocodex.android.ui.theme.BioCodexTheme
import app.biocodex.android.ui.vault.DocumentVaultScreen
import app.biocodex.android.ui.vault.EncryptedDocumentViewerScreen
import app.biocodex.android.ui.vault.LabImportReviewScreen
import app.biocodex.android.ui.vault.SecureCameraScreen

private object Routes {
    const val DASHBOARD = "dashboard"
    const val BIOMARKERS = "biomarkers"
    const val HISTORY = "history"
    const val VAULT = "vault"
    const val BIOMARKER_DETAIL = "biomarker_detail/{id}"
    const val BIOMARKER_COMPARE = "biomarker_compare"
    const val LAB_ENTRY = "lab_entry"
    const val DOC_VIEWER = "doc_viewer/{id}"
    const val SECURE_CAMERA = "secure_camera"
    const val LAB_IMPORT_REVIEW = "lab_import_review"
    const val SUMMARY_EXPORT = "summary_export"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val topLevelDestinations = listOf(
    TopLevelDestination(Routes.DASHBOARD, "Dashboard", Icons.Filled.SpaceDashboard, Icons.Outlined.SpaceDashboard),
    TopLevelDestination(Routes.BIOMARKERS, "Biomarkers", Icons.AutoMirrored.Filled.ShowChart, Icons.AutoMirrored.Outlined.ShowChart),
    TopLevelDestination(Routes.HISTORY, "History", Icons.Filled.HistoryEdu, Icons.Outlined.HistoryEdu),
    TopLevelDestination(Routes.VAULT, "Vault", Icons.Filled.FolderSpecial, Icons.Outlined.FolderSpecial)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BioCodexApp(viewModel: BioCodexViewModel) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val vaultMeta by viewModel.vaultMeta.collectAsStateWithLifecycle()
    val authError by viewModel.authError.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val darkOverride by viewModel.darkThemeOverride.collectAsStateWithLifecycle()

    val useDark = darkOverride ?: isSystemInDarkTheme()

    BioCodexTheme(darkTheme = useDark) {
        when (val state = authState) {
            is VaultAuthState.NeedsOnboarding -> {
                VaultOnboardingScreen(
                    viewModel = viewModel,
                    isBusy = isBusy,
                    errorMessage = authError
                )
            }

            is VaultAuthState.Locked -> {
                VaultLockScreen(
                    viewModel = viewModel,
                    biometricAvailable = state.biometricAvailable,
                    biometricInvalidatedNotice = state.biometricInvalidatedNotice,
                    isBusy = isBusy,
                    errorMessage = authError
                )
            }

            is VaultAuthState.Unlocked -> {
                UnlockedVaultShell(
                    viewModel = viewModel,
                    vaultMeta = vaultMeta,
                    isBusy = isBusy,
                    snackbarMsg = snackbarMsg
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UnlockedVaultShell(
    viewModel: BioCodexViewModel,
    vaultMeta: app.biocodex.android.core.crypto.VaultMeta?,
    isBusy: Boolean,
    snackbarMsg: String?
) {
    val navController = rememberNavController()
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route ?: Routes.DASHBOARD

    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfile.collectAsStateWithLifecycle()
    val definitions by viewModel.biomarkerDefinitions.collectAsStateWithLifecycle()
    val prefs by viewModel.biomarkerPrefs.collectAsStateWithLifecycle()
    val labResults by viewModel.labResults.collectAsStateWithLifecycle()
    val labSessions by viewModel.labSessions.collectAsStateWithLifecycle()
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val allergies by viewModel.allergies.collectAsStateWithLifecycle()
    val conditions by viewModel.conditions.collectAsStateWithLifecycle()
    val vaccinations by viewModel.vaccinations.collectAsStateWithLifecycle()
    val visits by viewModel.visits.collectAsStateWithLifecycle()
    val pendingExtraction by viewModel.pendingExtraction.collectAsStateWithLifecycle()

    var showProfileSheet by remember { mutableStateOf(false) }
    var showQuickAddMenu by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg)
            viewModel.consumeSnackbar()
        }
    }

    val isTopLevel = currentRoute in topLevelDestinations.map { it.route }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail && isTopLevel) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(Modifier.height(12.dp))
                    topLevelDestinations.forEach { dest ->
                        val selected = currentRoute == dest.route
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(Routes.DASHBOARD) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = dest.label
                                )
                            },
                            label = { Text(dest.label) }
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    if (isTopLevel) {
                        TopAppBar(
                            title = {
                                // Color-Coded Persistent Active Profile Switcher Pill
                                val accentColor = activeProfile?.let { Color(it.accentColor) }
                                    ?: MaterialTheme.colorScheme.primary
                                Surface(
                                    shape = RoundedCornerShape(24.dp),
                                    color = accentColor.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(24.dp))
                                        .clickable { showProfileSheet = true }
                                        .testTag("profile_switcher_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(accentColor),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                (activeProfile?.displayName ?: "B").take(1).uppercase(),
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Text(
                                            activeProfile?.displayName ?: "Profile",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 150.dp)
                                        )
                                        Icon(
                                            Icons.Filled.ArrowDropDown,
                                            contentDescription = "Switch profile",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { navController.navigate(Routes.SEARCH) },
                                    modifier = Modifier.testTag("topbar_search_button")
                                ) {
                                    Icon(Icons.Outlined.Search, contentDescription = "Search encrypted vault")
                                }
                                IconButton(
                                    onClick = { navController.navigate(Routes.SETTINGS) },
                                    modifier = Modifier.testTag("topbar_settings_button")
                                ) {
                                    Icon(Icons.Outlined.Settings, contentDescription = "Settings & Backups")
                                }
                                IconButton(
                                    onClick = { viewModel.lockVault() },
                                    modifier = Modifier.testTag("topbar_quick_lock_button")
                                ) {
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = "Quick Lock Vault",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (!useRail && isTopLevel) {
                        Column {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                tonalElevation = 0.dp
                            ) {
                                topLevelDestinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            navController.navigate(dest.route) {
                                                popUpTo(Routes.DASHBOARD) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.label
                                            )
                                        },
                                        label = { Text(dest.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (isTopLevel) {
                        Box {
                            ExtendedFloatingActionButton(
                                onClick = { showQuickAddMenu = true },
                                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                text = { Text("Quick Add") },
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.testTag("quick_add_fab")
                            )
                            DropdownMenu(
                                expanded = showQuickAddMenu,
                                onDismissRequest = { showQuickAddMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Log Lab Panel") },
                                    leadingIcon = { Icon(Icons.Outlined.AddChart, contentDescription = null) },
                                    onClick = { showQuickAddMenu = false; navController.navigate(Routes.LAB_ENTRY) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Secure Camera Photo") },
                                    leadingIcon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null) },
                                    onClick = { showQuickAddMenu = false; navController.navigate(Routes.SECURE_CAMERA) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Doctor Visit Summary PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                    onClick = { showQuickAddMenu = false; navController.navigate(Routes.SUMMARY_EXPORT) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Compare Biomarkers") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.CompareArrows, contentDescription = null) },
                                    onClick = { showQuickAddMenu = false; navController.navigate(Routes.BIOMARKER_COMPARE) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (isTopLevel) innerPadding else PaddingValues(0.dp))
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.DASHBOARD,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(Routes.DASHBOARD) {
                            DashboardScreen(
                                profile = activeProfile,
                                vaultMeta = vaultMeta,
                                allergies = allergies,
                                medications = medications,
                                labResults = labResults,
                                definitions = definitions,
                                prefs = prefs,
                                documents = documents,
                                onOpenBiomarker = { id -> navController.navigate("biomarker_detail/$id") },
                                onOpenDoctorSummary = { navController.navigate(Routes.SUMMARY_EXPORT) },
                                onOpenLabEntry = { navController.navigate(Routes.LAB_ENTRY) },
                                onOpenSettingsBackup = { navController.navigate(Routes.SETTINGS) },
                                onOpenCompare = { navController.navigate(Routes.BIOMARKER_COMPARE) }
                            )
                        }

                        composable(Routes.BIOMARKERS) {
                            BiomarkersDirectoryScreen(
                                profile = activeProfile,
                                definitions = definitions,
                                prefs = prefs,
                                labResults = labResults,
                                onOpenBiomarker = { id -> navController.navigate("biomarker_detail/$id") },
                                onOpenLabEntry = { navController.navigate(Routes.LAB_ENTRY) },
                                onOpenCompare = { navController.navigate(Routes.BIOMARKER_COMPARE) },
                                onCreateCustomBiomarker = { n, c, u, s, f, l, h ->
                                    viewModel.createCustomBiomarker(n, c, u, s, f, l, h)
                                }
                            )
                        }

                        composable(Routes.HISTORY) {
                            HistoryScreen(
                                profile = activeProfile,
                                medications = medications,
                                allergies = allergies,
                                conditions = conditions,
                                vaccinations = vaccinations,
                                visits = visits,
                                labSessions = labSessions,
                                documents = documents,
                                viewModel = viewModel
                            )
                        }

                        composable(Routes.VAULT) {
                            DocumentVaultScreen(
                                documents = documents,
                                viewModel = viewModel,
                                onOpenDocument = { id -> navController.navigate("doc_viewer/$id") },
                                onOpenSecureCamera = { navController.navigate(Routes.SECURE_CAMERA) },
                                onOpenExtractionReview = { navController.navigate(Routes.LAB_IMPORT_REVIEW) }
                            )
                        }

                        composable(
                            route = Routes.BIOMARKER_DETAIL,
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val bioId = backStackEntry.arguments?.getString("id").orEmpty()
                            BiomarkerDetailScreen(
                                biomarkerId = bioId,
                                profile = activeProfile,
                                definitions = definitions,
                                prefs = prefs,
                                labResults = labResults,
                                medications = medications,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenCompare = { navController.navigate(Routes.BIOMARKER_COMPARE) },
                                onOpenDocument = { docId -> navController.navigate("doc_viewer/$docId") }
                            )
                        }

                        composable(Routes.BIOMARKER_COMPARE) {
                            BiomarkerCompareScreen(
                                profile = activeProfile,
                                definitions = definitions,
                                labResults = labResults,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.LAB_ENTRY) {
                            LabBatchEntryScreen(
                                profile = activeProfile,
                                definitions = definitions,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = Routes.DOC_VIEWER,
                            arguments = listOf(navArgument("id") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val docId = backStackEntry.arguments?.getString("id").orEmpty()
                            val doc = documents.firstOrNull { it.id == docId }
                            EncryptedDocumentViewerScreen(
                                document = doc,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenExtractionReview = { navController.navigate(Routes.LAB_IMPORT_REVIEW) }
                            )
                        }

                        composable(Routes.SECURE_CAMERA) {
                            SecureCameraScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.LAB_IMPORT_REVIEW) {
                            LabImportReviewScreen(
                                outcome = pendingExtraction,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.SUMMARY_EXPORT) {
                            SummaryExportScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.SEARCH) {
                            GlobalSearchScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                onOpenBiomarker = { id -> navController.navigate("biomarker_detail/$id") },
                                onOpenDocument = { id -> navController.navigate("doc_viewer/$id") }
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }

                    if (isBusy) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 6.dp) {
                                Row(
                                    modifier = Modifier.padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                    Text("Encrypting / Processing…", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProfileSheet) {
        ProfileSwitcherSheet(
            profiles = profiles,
            activeProfile = activeProfile,
            viewModel = viewModel,
            onDismiss = { showProfileSheet = false }
        )
    }
}
