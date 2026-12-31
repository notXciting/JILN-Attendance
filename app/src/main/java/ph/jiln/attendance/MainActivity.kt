package ph.jiln.attendance

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import ph.jiln.attendance.data.ShortcutRoutes
import ph.jiln.attendance.ui.AppRoot
import ph.jiln.attendance.ui.AppViewModel
import ph.jiln.attendance.ui.JilnTheme

/**
 * Hosts the Compose app. Extends [FragmentActivity] (not plain
 * ComponentActivity) because BiometricPrompt needs a FragmentActivity to show
 * the phone's fingerprint / screen-lock prompt for app lock.
 */
class MainActivity : FragmentActivity() {

    private val viewModel: AppViewModel by viewModels()

    /**
     * Launcher shortcuts (long-press the app icon) arrive as an intent with a
     * `jiln://shortcut/…` data URI. A fresh launch queues the target for
     * AppRoot, which routes once settings are loaded and then clears it;
     * re-creating the activity (rotation, process death) keeps the existing
     * back stack instead of re-running the shortcut.
     */
    private var pendingShortcut by mutableStateOf<ShortcutRoutes.Target?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            pendingShortcut = ShortcutRoutes.targetForData(intent?.dataString)
        }
        setContent {
            val settings by viewModel.settings.collectAsState()
            val current = settings
            JilnTheme(
                themeMode = current?.themeMode ?: ph.jiln.attendance.data.ThemeMode.SYSTEM,
                accent = current?.accent ?: ph.jiln.attendance.data.AccentTheme.NAVY_GOLD,
                textScale = current?.textSize?.scale ?: 1f,
                uiScale = current?.uiSize?.scale ?: 1f,
                materialYou = current?.useMaterialYou ?: false,
                customAccentSeed = current?.customAccentSeed ?: 0
            ) {
                AppRoot(
                    viewModel = viewModel,
                    shortcut = pendingShortcut,
                    onShortcutConsumed = { pendingShortcut = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val target = ShortcutRoutes.targetForData(intent.dataString)
        if (target != null) pendingShortcut = target
    }

    override fun onStart() {
        super.onStart()
        // Re-lock after the configured idle timeout when coming back (1.7).
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        viewModel.onAppBackgrounded()
        viewModel.flushBackupOnStop()
        super.onStop()
    }
}
