package ph.jiln.attendance

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import ph.jiln.attendance.ui.AppRoot
import ph.jiln.attendance.ui.AppViewModel
import ph.jiln.attendance.ui.JilnTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsState()
            val current = settings
            JilnTheme(
                themeMode = current?.themeMode ?: ph.jiln.attendance.data.ThemeMode.SYSTEM,
                accent = current?.accent ?: ph.jiln.attendance.data.AccentTheme.NAVY_GOLD,
                textScale = current?.textSize?.scale ?: 1f,
                uiScale = current?.uiSize?.scale ?: 1f
            ) {
                AppRoot(viewModel)
            }
        }
    }

    override fun onStop() {
        viewModel.flushBackupOnStop()
        super.onStop()
    }
}
