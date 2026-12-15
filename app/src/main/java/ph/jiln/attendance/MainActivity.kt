package ph.jiln.attendance

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ph.jiln.attendance.ui.AppRoot
import ph.jiln.attendance.ui.AppViewModel
import ph.jiln.attendance.ui.JilnTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JilnTheme {
                AppRoot(viewModel)
            }
        }
    }

    override fun onStop() {
        viewModel.flushBackupOnStop()
        super.onStop()
    }
}
