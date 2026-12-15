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
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.FolderAccess
import ph.jiln.attendance.export.ExportPeriod

enum class Tab(val label: String) {
    HOME("Home"),
    MEMBERS("Members"),
    ATTENDANCE("Attendance"),
    EXPORT("Export"),
    SETTINGS("Settings")
}

sealed interface Route {
    data object Main : Route
    data class AddMember(val presetProfile: String? = null, val presentDateEpochDay: Long? = null) : Route
    data class MemberDetail(val memberId: Long) : Route
    data class EditMember(val memberId: Long) : Route
    data class ExportPreview(val period: ExportPeriod) : Route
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
                .background(JilnColors.Navy)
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

    // Light status-bar icons on the dark onboarding/preview screens,
    // dark icons on the light main screens.
    val isDarkScreen = !settings.onboardingDone || currentRoute is Route.ExportPreview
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
                BottomBar(tab = tab, onSelect = { goTab(it) })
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
                            onAddMember = { push(Route.AddMember()) },
                            onExport = { goTab(Tab.EXPORT) }
                        )
                        Tab.MEMBERS -> MembersScreen(
                            viewModel = viewModel,
                            onOpenMember = { push(Route.MemberDetail(it)) },
                            onAddMember = { push(Route.AddMember()) }
                        )
                        Tab.ATTENDANCE -> AttendanceScreen(
                            viewModel = viewModel,
                            onQuickAdd = { profileCode, dateEpochDay ->
                                push(Route.AddMember(presetProfile = profileCode, presentDateEpochDay = dateEpochDay))
                            }
                        )
                        Tab.EXPORT -> ExportScreen(
                            viewModel = viewModel,
                            selection = exportSelection,
                            onSelectionChange = { exportSelection = it },
                            onPreview = { push(Route.ExportPreview(it)) },
                            onChooseFolder = chooseFolder
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
                            onChooseFolder = chooseFolder
                        )
                    }
                }
                is Route.AddMember -> MemberFormScreen(
                    viewModel = viewModel,
                    existingMemberId = null,
                    presetProfile = route.presetProfile,
                    onDone = { newId ->
                        if (route.presentDateEpochDay != null && newId > 0) {
                            viewModel.setPresent(newId, route.presentDateEpochDay, true)
                        }
                        pop()
                    },
                    onCancel = { pop() }
                )
                is Route.MemberDetail -> MemberDetailScreen(
                    viewModel = viewModel,
                    memberId = route.memberId,
                    onBack = { pop() },
                    onEdit = { push(Route.EditMember(it)) },
                    onDeleted = { pop() }
                )
                is Route.EditMember -> MemberFormScreen(
                    viewModel = viewModel,
                    existingMemberId = route.memberId,
                    presetProfile = null,
                    onDone = { pop() },
                    onCancel = { pop() }
                )
                is Route.ExportPreview -> ExportPreviewScreen(
                    viewModel = viewModel,
                    period = route.period,
                    onBack = { pop() }
                )
            }
        }
    }
}

@Composable
private fun BottomBar(tab: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = Color.White) {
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
                label = { Text(itemTab.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = JilnColors.Navy,
                    selectedTextColor = JilnColors.Navy,
                    indicatorColor = JilnColors.HeaderBlue,
                    unselectedIconColor = JilnColors.MutedText,
                    unselectedTextColor = JilnColors.MutedText
                )
            )
        }
    }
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
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = JilnColors.GoldLight, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Works 100% offline — no internet needed", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = JilnColors.GoldLight, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Backups are saved in a folder you choose", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = JilnColors.GoldLight, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Export a monthly sheet that matches your DOCX", color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = JilnColors.Gold, contentColor = Color.White),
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
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Text("Continue without a folder for now", fontWeight = FontWeight.SemiBold)
        }
    }
}
