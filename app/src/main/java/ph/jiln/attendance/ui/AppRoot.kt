package ph.jiln.attendance.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.FolderAccess
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrExportSpec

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
        val presetHomeLocationUuid: String? = null,
        val createGuest: Boolean = false
    ) : Route
    data class MemberDetail(val personUuid: String) : Route
    data class EditMember(val personUuid: String) : Route
    data class ExportPreview(val period: ExportPeriod) : Route
    data object Appearance : Route
    data object Locations : Route
    data object GatheringTypes : Route
    data object Gatherings : Route
    data class AttendanceGathering(val gatheringUuid: String) : Route
    data class ReportSetup(
        val kind: ph.jiln.attendance.report.ReportKind,
        val state: ph.jiln.attendance.report.ReportSetupState = ph.jiln.attendance.report.ReportSetupState()
    ) : Route
    data class ReportPreview(val spec: ph.jiln.attendance.report.ReportSpec) : Route
    data class ScanQr(val gatheringUuid: String, val gatheringTitle: String? = null) : Route
    data class QrCardsPreview(val spec: QrExportSpec) : Route
}

@Composable
fun AppRoot(viewModel: AppViewModel) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull
    if (settings == null) {
        // Settings not loaded yet: hold the branded background (no onboarding flash).
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.primary)
        )
        return
    }
    val message by viewModel.message.collectAsState()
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
    var homeLocationSelection by remember { mutableStateOf<String?>(null) }
    val backStack = remember { mutableStateListOf<Route>(Route.Main) }
    val currentRoute = backStack.last()

    fun push(route: Route) {
        backStack += route
    }
    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }
    fun goTab(newTab: Tab) {
        tab = newTab
        while (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        backStack[0] = Route.Main
    }

    BackHandler(enabled = backStack.size > 1) { pop() }

    // Light status-bar icons on dark screens (onboarding, previews, dark theme).
    val effectiveDark = isDarkTheme(
        settings.themeMode, androidx.compose.foundation.isSystemInDarkTheme()
    )
    val isDarkScreen = !settings.onboardingDone || effectiveDark ||
        currentRoute is Route.ExportPreview || currentRoute is Route.ReportPreview ||
        currentRoute is Route.ScanQr || currentRoute is Route.QrCardsPreview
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

    // First-run onboarding.
    if (!settings.onboardingDone) {
        OnboardingScreen(
            onChooseFolder = chooseFolder,
            onContinueWithoutFolder = { viewModel.finishOnboarding() }
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (currentRoute is Route.Main) {
                BottomBar(
                    tab = tab,
                    onSelect = { goTab(it) },
                    tabLabelMode = settings.tabLabelMode
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (val route = currentRoute) {
                is Route.Main -> {
                    when (tab) {
                        Tab.HOME -> HomeScreen(
                            viewModel = viewModel,
                            onTakeAttendance = { goTab(Tab.ATTENDANCE) },
                            onTakeAttendanceForGathering = { target ->
                                attendanceSelection = AttendancePreset.selectionFor(target)
                                push(Route.AttendanceGathering(target.gatheringUuid))
                            },
                            onAddMember = { push(Route.AddMember()) },
                            onExport = { goTab(Tab.EXPORT) },
                            selectedLocationUuid = homeLocationSelection,
                            onSelectLocation = { homeLocationSelection = it }
                        )
                        Tab.MEMBERS -> MembersScreen(
                            viewModel = viewModel,
                            onOpenMember = { push(Route.MemberDetail(it)) },
                            onAddMember = { push(Route.AddMember()) }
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
                            onOpenSettings = { goTab(Tab.SETTINGS) }
                        )
                        Tab.EXPORT -> ExportScreen(
                            viewModel = viewModel,
                            selection = exportSelection,
                            onSelectionChange = { exportSelection = it },
                            onPreview = { push(Route.ExportPreview(it)) },
                            onChooseFolder = chooseFolder,
                            onOpenReport = { kind -> push(Route.ReportSetup(kind)) },
                            onOpenQrPreview = { spec -> push(Route.QrCardsPreview(spec)) }
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
                            onChooseFolder = chooseFolder,
                            onOpenAppearance = { push(Route.Appearance) },
                            onOpenLocations = { push(Route.Locations) },
                            onOpenGatheringTypes = { push(Route.GatheringTypes) },
                            onOpenGatherings = { push(Route.Gatherings) }
                        )
                    }
                }
                is Route.AddMember -> MemberFormScreen(
                    viewModel = viewModel,
                    existingPersonUuid = null,
                    presetProfile = route.presetProfile,
                    presetHomeLocationUuid = route.presetHomeLocationUuid,
                    guestMode = route.createGuest,
                    onDone = { newUuid ->
                        when {
                            route.presentGatheringUuid != null && newUuid.isNotBlank() ->
                                viewModel.setAttendance(
                                    newUuid, route.presentGatheringUuid, true,
                                    ph.jiln.attendance.data.AttendanceRole.ATTENDEE
                                )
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
                    onDeleted = { pop() }
                )
                is Route.EditMember -> MemberFormScreen(
                    viewModel = viewModel,
                    existingPersonUuid = route.personUuid,
                    presetProfile = null,
                    onDone = { pop() },
                    onCancel = { pop() }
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
                is Route.Locations -> LocationsScreen(viewModel = viewModel, onBack = { pop() })
                is Route.GatheringTypes -> GatheringTypesScreen(viewModel = viewModel, onBack = { pop() })
                is Route.Gatherings -> GatheringsScreen(
                    viewModel = viewModel,
                    onBack = { pop() },
                    onOpenGathering = { gathering ->
                        attendanceSelection = AttendancePreset.selectionFor(gathering)
                        push(Route.AttendanceGathering(gathering.uuid))
                    }
                )
                is Route.AttendanceGathering -> AttendanceScreen(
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
                    onOpenSettings = { goTab(Tab.SETTINGS) }
                )
                is Route.ReportSetup -> ReportSetupScreen(
                    viewModel = viewModel,
                    kind = route.kind,
                    state = route.state,
                    onStateChange = { newState ->
                        backStack[backStack.lastIndex] = route.copy(state = newState)
                    },
                    onBack = { pop() },
                    onPreview = { push(Route.ReportPreview(it)) }
                )
                is Route.ReportPreview -> ReportPreviewScreen(
                    viewModel = viewModel,
                    spec = route.spec,
                    onBack = { pop() }
                )
                is Route.ScanQr -> ScanQrScreen(
                    viewModel = viewModel,
                    gatheringUuid = route.gatheringUuid,
                    gatheringTitle = route.gatheringTitle,
                    onBack = { pop() }
                )
                is Route.QrCardsPreview -> QrCardsPreviewScreen(
                    viewModel = viewModel,
                    spec = route.spec,
                    onBack = { pop() }
                )
            }
        }
    }
}

@Composable
private fun BottomBar(
    tab: Tab,
    onSelect: (Tab) -> Unit,
    tabLabelMode: ph.jiln.attendance.data.TabLabelMode
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.heightIn(min = 80.dp)
    ) {
        val items = listOf(
            Tab.HOME to Icons.Filled.Home,
            Tab.MEMBERS to Icons.Filled.People,
            Tab.ATTENDANCE to Icons.Filled.CalendarMonth,
            Tab.EXPORT to Icons.Filled.Share,
            Tab.SETTINGS to Icons.Filled.Folder
        )
        for ((itemTab, icon) in items) {
            NavigationBarItem(
                selected = tab == itemTab,
                onClick = { onSelect(itemTab) },
                icon = { Icon(icon, contentDescription = itemTab.label) },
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

@Composable
private fun OnboardingScreen(onChooseFolder: () -> Unit, onContinueWithoutFolder: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JilnColors.Navy)
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(R.drawable.logo_header),
            contentDescription = "Jesus Is Lord Church Nabua",
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(16.dp)
        )
        Spacer(Modifier.height(28.dp))
        Text(
            text = "Sunday Attendance",
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Record Sunday service attendance for JILN Nabua — members, profiles, and monthly sheets.",
            style = MaterialTheme.typography.bodyLarge,
            color = Color(0xFFD3DEEF),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Works 100% offline — no internet needed", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Backups are saved in a folder you choose", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Export a monthly sheet that matches your DOCX", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = Color.White),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Filled.Folder, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Choose backup folder", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Backups go in a Backups subfolder and exported sheets in an Exports subfolder inside this folder.",
            color = Color(0xFFB8C4D6),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        OutlinedButton(
            onClick = onContinueWithoutFolder,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Text("Continue without a folder for now", fontWeight = FontWeight.SemiBold)
        }
    }
}
