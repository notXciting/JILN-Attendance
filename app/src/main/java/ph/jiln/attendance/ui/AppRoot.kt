package ph.jiln.attendance.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ph.jiln.attendance.data.FolderAccess
import ph.jiln.attendance.data.ShortcutRoutes
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrExportSpec
import java.time.LocalDate

enum class Tab(val label: String) {
    HOME("Home"),
    MEMBERS("Members"),
    ATTENDANCE("Attendance"),
    EXPORT("Export"),
    SETTINGS("Settings")
}

sealed interface Route {
    data object Main : Route
    data class AddMember(
        val presetProfile: String? = null,
        val presentDateEpochDay: Long? = null,
        val presentGatheringUuid: String? = null,
        val createGuest: Boolean = false
    ) : Route
    data class MemberDetail(val personUuid: String) : Route
    data class EditMember(val personUuid: String) : Route
    data class ExportPreview(val period: ExportPeriod) : Route
    data object Appearance : Route
    data object GatheringTypes : Route
    /** [openPasswordDialog] opens the change-password dialog straight away. */
    data class Backups(val openPasswordDialog: Boolean = false) : Route
    data object Gatherings : Route
    data class AttendanceGathering(val gatheringUuid: String) : Route
    data class ReportSetup(
        val kind: ph.jiln.attendance.report.ReportKind,
        val state: ph.jiln.attendance.report.ReportSetupState = ph.jiln.attendance.report.ReportSetupState()
    ) : Route
    data class ReportPreview(
        val spec: ph.jiln.attendance.report.ReportSpec,
        val format: ph.jiln.attendance.report.ReportFormat =
            ph.jiln.attendance.report.ReportFormat.PDF
    ) : Route
    data class ScanQr(val gatheringUuid: String, val gatheringTitle: String? = null) : Route
    data class QrCardsPreview(val spec: QrExportSpec) : Route
    data class QrImagePreview(val spec: QrExportSpec) : Route
    data class EventListPreview(val gatheringUuid: String) : Route
    data object Search : Route
    data class Help(val topicId: String? = null) : Route
    data object CareQueue : Route
    data object Insights : Route
    data class PacketPreview(val spec: ph.jiln.attendance.report.ReportPacketSpec) : Route
    data object Packets : Route
    data object Trash : Route
}

/**
 * One entry on the hand-rolled back stack. [id] keys the navigation
 * transition so in-place route updates (e.g. a report setup option changing)
 * do not replay the push animation; [depth] gives the transition direction.
 */
private data class NavEntry(val id: Long, val route: Route, val depth: Int)

@Composable
fun AppRoot(
    viewModel: AppViewModel,
    shortcut: ShortcutRoutes.Target? = null,
    onShortcutConsumed: () -> Unit = {}
) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull
    val lockReady by viewModel.appLockReady.collectAsState()
    if (settings == null || !lockReady) {
        // Settings not loaded yet: hold the branded navy backdrop (same color
        // as the system splash) so cold start never flashes the dark-theme
        // light primary color.
        Box(
            Modifier
                .fillMaxSize()
                .background(JilnColors.Navy)
        )
        return
    }
    val locked by viewModel.locked.collectAsState()
    // Block screenshots and the recent-apps thumbnail while the setting is on
    // (it is on by default during onboarding; see Settings → Security & privacy).
    SecureScreen(enabled = settings.blockScreenshots)
    if (locked) {
        LockScreen(viewModel = viewModel)
        return
    }
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val message by viewModel.message.collectAsState()
    val passwordKept by viewModel.backupPasswordKept.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            val name = FolderAccess.displayName(context, uri.toString())
            viewModel.setFolder(uri.toString(), name)
        }
    }
    val chooseFolder: () -> Unit = { folderLauncher.launch(null) }

    var tab by remember { mutableStateOf(Tab.HOME) }
    var exportSelection by remember { mutableStateOf(ExportSelection()) }
    var attendanceSelection by remember { mutableStateOf(AttendanceSelection()) }
    var searchQuery by remember { mutableStateOf("") }
    var nextNavId by remember { mutableLongStateOf(1L) }
    val backStack = remember { mutableStateListOf(NavEntry(0L, Route.Main, 0)) }
    // Keeps each screen's saveable state (scroll positions, filters, list
    // positions) while it is off-screen behind another route or tab, so
    // going back to a page returns to the same place instead of the top.
    val screenState = rememberSaveableStateHolder()
    // Scroll positions of top-level screens, kept outside the screen
    // composables so Back from a preview (or switching tabs) lands in the
    // same place instead of jumping to the top.
    val scrollMemory = remember { ScrollMemory() }
    val current = backStack.last()
    val currentRoute = current.route
    // "Are you sure?" dialog state for leaving the app with a back gesture.
    var exitConfirm by remember { mutableStateOf(false) }
    // Adaptive layout (5.2): phones keep the bottom bar; tablets, foldables
    // and landscape phones (600dp and wider) get a side navigation rail so
    // lists keep their full height.
    val wideLayout = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600

    fun push(route: Route) {
        backStack += NavEntry(nextNavId++, route, backStack.size)
    }
    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
    fun goTab(newTab: Tab) {
        tab = newTab
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        if (backStack[0].route != Route.Main) {
            backStack[0] = NavEntry(nextNavId++, Route.Main, 0)
        }
    }

    BackHandler(enabled = backStack.size > 1) { pop() }
    // At the root of the app a back gesture used to close it straight away,
    // and it is easy to trigger by accident: go back to Home from another tab
    // first, and on Home ask before leaving.
    BackHandler(enabled = settings.onboardingDone && backStack.size <= 1) {
        if (exitConfirm) {
            exitConfirm = false
        } else if (tab != Tab.HOME) {
            goTab(Tab.HOME)
        } else {
            exitConfirm = true
        }
    }

    // Light status-bar icons on dark screens (onboarding, previews, dark theme).
    val effectiveDark = isDarkTheme(
        settings.themeMode, androidx.compose.foundation.isSystemInDarkTheme()
    )
    val isDarkScreen = !settings.onboardingDone || effectiveDark ||
        currentRoute is Route.ExportPreview || currentRoute is Route.ReportPreview ||
        currentRoute is Route.PacketPreview || currentRoute is Route.ScanQr ||
        currentRoute is Route.QrCardsPreview || currentRoute is Route.QrImagePreview ||
        currentRoute is Route.EventListPreview
    SideEffect {
        val activity = context as? Activity
        if (activity != null) {
            val controller = androidx.core.view.WindowCompat.getInsetsController(
                activity.window, activity.window.decorView
            )
            controller.isAppearanceLightStatusBars = !isDarkScreen
            controller.isAppearanceLightNavigationBars = !isDarkScreen
        }
    }

    // "Change password" from the password-kept notice opens the Backups page
    // with its change-password dialog already showing.
    val openChangeBackupPassword: () -> Unit = {
        viewModel.dismissBackupPasswordKept()
        goTab(Tab.SETTINGS)
        push(Route.Backups(openPasswordDialog = true))
    }

    // First-run setup: one location per phone, from a typed name or a backup.
    if (!settings.onboardingDone) {
        SetupScreen(viewModel = viewModel, onChooseFolder = chooseFolder)
        if (passwordKept) {
            BackupPasswordKeptDialog(
                onOk = { viewModel.dismissBackupPasswordKept() },
                onChangePassword = openChangeBackupPassword
            )
        }
        return
    }

    // Launcher shortcut (long-press the app icon): route once, then clear it
    // so re-entering Home later does not replay the shortcut.
    LaunchedEffect(shortcut) {
        val target = shortcut ?: return@LaunchedEffect
        when (target) {
            ShortcutRoutes.Target.TAKE_ATTENDANCE -> goTab(Tab.ATTENDANCE)
            ShortcutRoutes.Target.SCAN_QR -> {
                val gathering = ShortcutRoutes.scanTarget(
                    gatherings = gatherings,
                    locationUuid = locations.firstOrNull()?.uuid,
                    todayEpochDay = LocalDate.now().toEpochDay()
                )
                if (gathering != null) {
                    attendanceSelection = AttendancePreset.selectionFor(gathering)
                    push(Route.ScanQr(gathering.uuid, gathering.title))
                } else {
                    // No gathering yet: open Attendance so the leader can add one.
                    goTab(Tab.ATTENDANCE)
                }
            }
            ShortcutRoutes.Target.ADD_MEMBER -> push(Route.AddMember())
        }
        onShortcutConsumed()
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary
                )
            }
        },
        bottomBar = {
            if (currentRoute is Route.Main && !wideLayout) {
                BottomBar(
                    tab = tab,
                    onSelect = { goTab(it) },
                    tabLabelMode = settings.tabLabelMode
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        // Full-screen dark pages draw behind the status/navigation bars and
        // apply their own insets, so the status icons sit on the page's dark
        // background instead of the scaffold's light container color.
        val isFullscreenRoute = currentRoute is Route.ScanQr ||
            currentRoute is Route.QrCardsPreview ||
            currentRoute is Route.QrImagePreview ||
            currentRoute is Route.EventListPreview ||
            currentRoute is Route.ExportPreview ||
            currentRoute is Route.ReportPreview ||
            currentRoute is Route.PacketPreview
        Row(Modifier.fillMaxSize()) {
        if (currentRoute is Route.Main && wideLayout) {
            RailBar(
                tab = tab,
                onSelect = { goTab(it) },
                tabLabelMode = settings.tabLabelMode
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(
                    if (isFullscreenRoute) Modifier
                    else Modifier
                        .padding(
                            top = padding.calculateTopPadding(),
                            bottom = padding.calculateBottomPadding()
                        )
                        // Screens that call imePadding()/safeDrawing() below then subtract the
                        // insets already applied here, so nothing is padded twice above the keyboard.
                        .consumeWindowInsets(padding)
                )
        ) {
            CompositionLocalProvider(LocalScrollMemory provides scrollMemory) {
            AnimatedContent(
                targetState = current,
                contentKey = { it.id },
                transitionSpec = {
                    when {
                        targetState.depth > initialState.depth ->
                            (slideInHorizontally(tween(260)) { it / 5 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(220)) { -it / 10 } + fadeOut(tween(180)))
                        targetState.depth < initialState.depth ->
                            (slideInHorizontally(tween(260)) { -it / 10 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(220)) { it / 5 } + fadeOut(tween(180)))
                        else -> fadeIn(tween(200)) togetherWith fadeOut(tween(200))
                    }.using(SizeTransform(clip = false))
                },
                label = "route",
                modifier = Modifier.fillMaxSize()
            ) { entry ->
                screenState.SaveableStateProvider(entry.id) {
                Box(Modifier.fillMaxSize()) {
                    when (val route = entry.route) {
                        is Route.Main -> {
                            AnimatedContent(
                                targetState = tab,
                                transitionSpec = {
                                    fadeIn(tween(220, delayMillis = 40)) togetherWith fadeOut(tween(120))
                                },
                                label = "tab",
                                modifier = Modifier.fillMaxSize()
                            ) { activeTab ->
                                // Each tab keeps its own scroll position when
                                // switching tabs or returning from a preview.
                                screenState.SaveableStateProvider("tab-${activeTab.name}") {
                                Box(Modifier.fillMaxSize()) {
                                    when (activeTab) {
                                        Tab.HOME -> Column(Modifier.fillMaxSize()) {
                                            DemoBanner(
                                                active = settings.demoActive,
                                                onRemove = { viewModel.clearDemoData() }
                                            )
                                            HomeScreen(
                                            viewModel = viewModel,
                                            onTakeAttendance = { goTab(Tab.ATTENDANCE) },
                                            onTakeAttendanceForGathering = { target ->
                                                // Open the Attendance tab on that Sunday, with the
                                                // bottom navigation bar still visible.
                                                attendanceSelection = AttendancePreset.selectionFor(target)
                                                goTab(Tab.ATTENDANCE)
                                            },
                                            onAddMember = { push(Route.AddMember()) },
                                            onExport = { goTab(Tab.EXPORT) },
                                            onOpenSettings = { goTab(Tab.SETTINGS) },
                                            onOpenSearch = {
                                                searchQuery = ""
                                                push(Route.Search)
                                            },
                                            onOpenCare = { push(Route.CareQueue) },
                                            onOpenInsights = { push(Route.Insights) },
                                            onOpenPackets = { push(Route.Packets) },
                                            onOpenPacketPreview = { spec -> push(Route.PacketPreview(spec)) },
                                            onChooseFolder = chooseFolder
                                            )
                                        }
                                        Tab.MEMBERS -> MembersScreen(
                                            viewModel = viewModel,
                                            onOpenMember = { push(Route.MemberDetail(it)) },
                                            onAddMember = { push(Route.AddMember()) },
                                            onOpenTrash = { push(Route.Trash) }
                                        )
                                        Tab.ATTENDANCE -> AttendanceScreen(
                                            viewModel = viewModel,
                                            selection = attendanceSelection,
                                            onSelectionChange = { attendanceSelection = it },
                                            onQuickAddGathering = { profileCode, gatheringUuid ->
                                                push(
                                                    Route.AddMember(
                                                        presetProfile = profileCode,
                                                        presentGatheringUuid = gatheringUuid,
                                                        createGuest = true
                                                    )
                                                )
                                            },
                                            onScanQr = { gatheringUuid -> push(Route.ScanQr(gatheringUuid)) },
                                            onNewGathering = { push(Route.Gatherings) },
                                            onOpenCare = { push(Route.CareQueue) }
                                        )
                                        Tab.EXPORT -> ExportScreen(
                                            viewModel = viewModel,
                                            selection = exportSelection,
                                            onSelectionChange = { exportSelection = it },
                                            onPreview = { push(Route.ExportPreview(it)) },
                                            onChooseFolder = chooseFolder,
                                            onOpenReport = { kind ->
                                                push(Route.ReportSetup(kind, viewModel.initialReportState(kind)))
                                            },
                                            onOpenQrPreview = { spec -> push(Route.QrCardsPreview(spec)) },
                                            onOpenQrImagePreview = { spec -> push(Route.QrImagePreview(spec)) },
                                            onOpenPulse = { push(Route.Insights) },
                                            onOpenPackets = { push(Route.Packets) }
                                        )
                                        Tab.SETTINGS -> SettingsScreen(
                                            viewModel = viewModel,
                                            onChooseFolder = chooseFolder,
                                            onOpenAppearance = { push(Route.Appearance) },
                                            onOpenGatheringTypes = { push(Route.GatheringTypes) },
                                            onOpenGatherings = { push(Route.Gatherings) },
                                            onOpenBackups = { push(Route.Backups()) },
                                            onOpenHelp = { push(Route.Help()) },
                                            onOpenCare = { push(Route.CareQueue) }
                                        )
                                    }
                                }
                                }
                            }
                        }
                        is Route.AddMember -> MemberFormScreen(
                            viewModel = viewModel,
                            existingPersonUuid = null,
                            presetProfile = route.presetProfile,
                            guestMode = route.createGuest,
                            onDone = { newUuid ->
                                when {
                                    route.presentGatheringUuid != null && newUuid.isNotBlank() ->
                                        viewModel.setAttendance(newUuid, route.presentGatheringUuid, true)
                                    route.presentDateEpochDay != null && newUuid.isNotBlank() ->
                                        viewModel.setPresent(newUuid, route.presentDateEpochDay, true)
                                }
                                pop()
                            },
                            onCancel = { pop() }
                        )
                        is Route.MemberDetail -> MemberDetailScreen(
                            viewModel = viewModel,
                            personUuid = route.personUuid,
                            onBack = { pop() },
                            onEdit = { push(Route.EditMember(it)) },
                            onDeleted = { pop() },
                            onMakeIdCard = { personUuid ->
                                exportSelection = exportSelection.copy(
                                    section = ExportSection.QR_CARDS,
                                    qrSelectedMemberUuids = setOf(personUuid)
                                )
                                goTab(Tab.EXPORT)
                            }
                        )
                        is Route.EditMember -> MemberFormScreen(
                            viewModel = viewModel,
                            existingPersonUuid = route.personUuid,
                            presetProfile = null,
                            onDone = { pop() },
                            onCancel = { pop() }
                        )
                        is Route.Trash -> TrashScreen(
                            viewModel = viewModel,
                            onBack = { pop() }
                        )
                        is Route.ExportPreview -> ExportPreviewScreen(
                            viewModel = viewModel,
                            period = route.period,
                            onBack = { pop() }
                        )
                        is Route.Appearance -> AppearanceScreen(
                            viewModel = viewModel,
                            onBack = { pop() }
                        )
                        is Route.Backups -> BackupsScreen(
                            viewModel = viewModel,
                            onBack = { pop() },
                            onChooseFolder = chooseFolder,
                            openPasswordDialog = route.openPasswordDialog
                        )
                        is Route.GatheringTypes -> GatheringTypesScreen(viewModel = viewModel, onBack = { pop() })
                        is Route.Gatherings -> GatheringsScreen(
                            viewModel = viewModel,
                            onBack = { pop() },
                            onOpenGathering = { gathering ->
                                attendanceSelection = AttendancePreset.selectionFor(gathering)
                                push(Route.AttendanceGathering(gathering.uuid))
                            },
                            onOpenEventList = { gathering ->
                                push(Route.EventListPreview(gathering.uuid))
                            }
                        )
                        is Route.AttendanceGathering -> AttendanceScreen(
                            viewModel = viewModel,
                            selection = attendanceSelection,
                            onSelectionChange = { attendanceSelection = it },
                            onBack = { pop() },
                            onQuickAddGathering = { profileCode, gatheringUuid ->
                                push(
                                    Route.AddMember(
                                        presetProfile = profileCode,
                                        presentGatheringUuid = gatheringUuid,
                                        createGuest = true
                                    )
                                )
                            },
                            onScanQr = { gatheringUuid -> push(Route.ScanQr(gatheringUuid)) },
                            onNewGathering = { push(Route.Gatherings) },
                            onOpenCare = { push(Route.CareQueue) }
                        )
                        is Route.ReportSetup -> ReportSetupScreen(
                            viewModel = viewModel,
                            kind = route.kind,
                            state = route.state,
                            onStateChange = { newState ->
                                // Non-Overall pages remember their filters; dates
                                // reopen on the current period next time.
                                viewModel.rememberReportFilters(route.kind, newState)
                                val index = backStack.indexOfLast { it.id == entry.id }
                                if (index >= 0) {
                                    backStack[index] = backStack[index].copy(route = route.copy(state = newState))
                                }
                            },
                            onBack = { pop() },
                            onPreview = { spec, format -> push(Route.ReportPreview(spec, format)) }
                        )
                        is Route.ReportPreview -> ReportPreviewScreen(
                            viewModel = viewModel,
                            spec = route.spec,
                            format = route.format,
                            onBack = { pop() }
                        )
                        is Route.ScanQr -> ScanQrScreen(
                            viewModel = viewModel,
                            gatheringUuid = route.gatheringUuid,
                            gatheringTitle = route.gatheringTitle,
                            onNewVisitor = {
                                push(
                                    Route.AddMember(
                                        presetProfile = ph.jiln.attendance.data.Profile.FT.code,
                                        presentGatheringUuid = route.gatheringUuid,
                                        createGuest = true
                                    )
                                )
                            },
                            onBack = { pop() }
                        )
                        is Route.QrCardsPreview -> QrCardsPreviewScreen(
                            viewModel = viewModel,
                            spec = route.spec,
                            onBack = { pop() }
                        )
                        is Route.QrImagePreview -> QrImagePreviewScreen(
                            viewModel = viewModel,
                            spec = route.spec,
                            onBack = { pop() }
                        )
                        is Route.EventListPreview -> EventListPreviewScreen(
                            viewModel = viewModel,
                            gatheringUuid = route.gatheringUuid,
                            onBack = { pop() }
                        )
                        is Route.Search -> GlobalSearchScreen(
                            viewModel = viewModel,
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            onBack = { pop() },
                            onResult = { result ->
                                val key = result.actionKey
                                when {
                                    key.startsWith("member:") -> {
                                        searchQuery = ""
                                        push(Route.MemberDetail(key.removePrefix("member:")))
                                    }
                                    key.startsWith("gathering:") -> {
                                        searchQuery = ""
                                        val uuid = key.removePrefix("gathering:")
                                        val gathering = gatherings.firstOrNull { it.uuid == uuid }
                                        if (gathering != null) {
                                            attendanceSelection = AttendancePreset.selectionFor(gathering)
                                        }
                                        goTab(Tab.ATTENDANCE)
                                    }
                                    key.startsWith("report:") -> {
                                        searchQuery = ""
                                        val kind = runCatching {
                                            ph.jiln.attendance.report.ReportKind.valueOf(key.removePrefix("report:"))
                                        }.getOrNull()
                                        if (kind != null) {
                                            goTab(Tab.EXPORT)
                                            push(Route.ReportSetup(kind, viewModel.initialReportState(kind)))
                                        }
                                    }
                                    key == "settings:appearance" -> {
                                        searchQuery = ""
                                        goTab(Tab.SETTINGS)
                                        push(Route.Appearance)
                                    }
                                    key == "settings:backups" -> {
                                        searchQuery = ""
                                        goTab(Tab.SETTINGS)
                                        push(Route.Backups())
                                    }
                                    key == "settings:gatherings" -> {
                                        searchQuery = ""
                                        goTab(Tab.SETTINGS)
                                        push(Route.Gatherings)
                                    }
                                    key == "settings:gathering-types" -> {
                                        searchQuery = ""
                                        goTab(Tab.SETTINGS)
                                        push(Route.GatheringTypes)
                                    }
                                    key == "help" -> {
                                        searchQuery = ""
                                        push(Route.Help())
                                    }
                                    key.startsWith("help:") -> {
                                        searchQuery = ""
                                        push(Route.Help(key.removePrefix("help:")))
                                    }
                                }
                            }
                        )
                        is Route.Help -> HelpScreen(
                            focusTopicId = route.topicId,
                            onBack = { pop() }
                        )
                        is Route.CareQueue -> CareQueueScreen(
                            viewModel = viewModel,
                            onBack = { pop() },
                            onOpenMember = { push(Route.MemberDetail(it)) }
                        )
                        is Route.Insights -> InsightsScreen(
                            viewModel = viewModel,
                            onBack = { pop() },
                            onOpenMember = { push(Route.MemberDetail(it)) },
                            onOpenCare = { push(Route.CareQueue) },
                            onOpenSettings = { goTab(Tab.SETTINGS) }
                        )
                        is Route.Packets -> PacketScreen(
                            viewModel = viewModel,
                            onBack = { pop() },
                            onPreview = { spec -> push(Route.PacketPreview(spec)) }
                        )
                        is Route.PacketPreview -> PacketPreviewScreen(
                            viewModel = viewModel,
                            spec = route.spec,
                            onBack = { pop() }
                        )
                    }
                }
                }
            }
            }
        }
        }
    }
    // Shown over the main UI (and over Home right after a setup restore).
    if (passwordKept) {
        BackupPasswordKeptDialog(
            onOk = { viewModel.dismissBackupPasswordKept() },
            onChangePassword = openChangeBackupPassword
        )
    }
    // One-time "What's new" after an update (5.5).
    if (ph.jiln.attendance.data.WhatsNew.shouldShow(settings.lastSeenWhatsNew)) {
        WhatsNewDialog(
            versionCode = ph.jiln.attendance.data.WhatsNew.VERSION_CODE,
            onDismiss = {
                viewModel.markWhatsNewSeen(ph.jiln.attendance.data.WhatsNew.VERSION_CODE)
            }
        )
    }
    // "Are you sure?" before leaving the app: a stray back gesture used to
    // minimise it straight away.
    if (exitConfirm) {
        AlertDialog(
            onDismissRequest = { exitConfirm = false },
            title = {
                Text(
                    "Exit JILN Attendance?",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    "Are you sure you want to exit the app? Everything you marked is already saved on this phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    exitConfirm = false
                    (context as? Activity)?.finish()
                }) {
                    Text("Exit")
                }
            },
            dismissButton = {
                TextButton(onClick = { exitConfirm = false }) {
                    Text("Stay")
                }
            }
        )
    }
}

/**
 * Dialog shown after restoring a password-protected backup on a phone that
 * had no backup password: the entered password was kept for new backups.
 */
@Composable
private fun BackupPasswordKeptDialog(
    onOk: () -> Unit,
    onChangePassword: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onOk,
        title = {
            Text(
                "Backup password kept",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                "New backups on this phone will use the same password.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onChangePassword) {
                Text(
                    "Change password",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onOk) {
                Text("OK", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

/** Bottom-bar icon: filled when the tab is selected, outlined otherwise. */
internal fun tabIcon(tab: Tab, selected: Boolean): ImageVector =
    if (selected) {
        when (tab) {
            Tab.HOME -> Icons.Filled.Home
            Tab.MEMBERS -> Icons.Filled.People
            Tab.ATTENDANCE -> Icons.Filled.CalendarMonth
            Tab.EXPORT -> Icons.Filled.FileDownload
            Tab.SETTINGS -> Icons.Filled.Settings
        }
    } else {
        tabIconOutlined(tab)
    }

@Composable
private fun BottomBar(
    tab: Tab,
    onSelect: (Tab) -> Unit,
    tabLabelMode: ph.jiln.attendance.data.TabLabelMode
) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier.heightIn(min = 80.dp)
        ) {
            for (itemTab in Tab.entries) {
                val selected = tab == itemTab
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelect(itemTab) },
                    icon = { Icon(tabIcon(itemTab, selected), contentDescription = itemTab.label) },
                    alwaysShowLabel = tabLabelMode != ph.jiln.attendance.data.TabLabelMode.ICONS_ONLY,
                    label = {
                        if (tabLabelMode != ph.jiln.attendance.data.TabLabelMode.ICONS_ONLY) {
                            FittedTabLabel(
                                text = itemTab.label,
                                autoFit = tabLabelMode == ph.jiln.attendance.data.TabLabelMode.AUTO
                            )
                        }
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    }
}

/** Side navigation rail for wide screens (5.2): same tabs, stacked vertically. */
@Composable
private fun RailBar(
    tab: Tab,
    onSelect: (Tab) -> Unit,
    tabLabelMode: ph.jiln.attendance.data.TabLabelMode
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        header = {
            Icon(
                Icons.Filled.CalendarMonth,
                contentDescription = "JILN Attendance",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    ) {
        for (itemTab in Tab.entries) {
            val selected = tab == itemTab
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(itemTab) },
                icon = { Icon(tabIcon(itemTab, selected), contentDescription = itemTab.label) },
                label = {
                    if (tabLabelMode != ph.jiln.attendance.data.TabLabelMode.ICONS_ONLY) {
                        Text(
                            text = itemTab.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                },
                alwaysShowLabel = tabLabelMode != ph.jiln.attendance.data.TabLabelMode.ICONS_ONLY
            )
        }
    }
}

/**
 * One-line tab label that never wraps or clips: in Auto mode its font size
 * shrinks (floor 9 sp) until the measured text fits the item width — this
 * is what keeps "Attendance" on one row at 2.0x system font scale.
 */
@Composable
internal fun FittedTabLabel(
    text: String,
    autoFit: Boolean,
    color: Color = Color.Unspecified
) {
    val baseStyle = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The label slot inside NavigationBarItem does not report its width
    // reliably, so derive it from the screen: 5 tabs share the full width.
    // 24dp safety margin covers the nav item's internal label padding,
    // with an extra 5% shrink so adjacent labels never touch.
    val slotWidthDp = (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp / 5f - 24f) * 0.95f
    val fontSize = if (autoFit) {
        val availablePx = with(density) { slotWidthDp.dp.toPx() }
        val measuredWidthPx = measurer.measure(
            androidx.compose.ui.text.AnnotatedString(text), baseStyle
        ).size.width.toFloat()
        // The 9sp readability floor applies to the *rendered* size, so at a
        // 2.0x font scale the pre-scale floor is 9 / 2.0 = 4.5sp.
        val minRenderedSp = 9f
        val minSp = (minRenderedSp / density.fontScale).coerceAtLeast(3f)
        ph.jiln.attendance.data.AppearanceMath.fittedLabelSp(
            baseSp = baseStyle.fontSize.value,
            textWidthAtBasePx = measuredWidthPx,
            availableWidthPx = availablePx,
            minSp = minSp
        ).sp
    } else {
        baseStyle.fontSize
    }
    Text(
        text = text,
        style = baseStyle.copy(fontSize = fontSize),
        color = color,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center
    )
}
