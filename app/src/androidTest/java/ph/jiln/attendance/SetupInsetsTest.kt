package ph.jiln.attendance

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.ui.AppViewModel
import ph.jiln.attendance.ui.JilnTheme
import ph.jiln.attendance.ui.SetupScreen

/**
 * Bug 1 regression: with edge-to-edge enabled, the setup screen's logo must
 * start at or below the status-bar inset instead of sliding under the clock.
 */
@RunWith(AndroidJUnit4::class)
class SetupInsetsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun setupLogoStartsBelowStatusBar() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val viewModel = AppViewModel(app)
        composeRule.setContent {
            JilnTheme {
                SetupScreen(viewModel = viewModel, onChooseFolder = {})
            }
        }
        composeRule.waitForIdle()

        val logo = composeRule.onNodeWithContentDescription("Jesus Is Lord Church Nabua")
        logo.assertIsDisplayed()
        val logoTopPx = logo.fetchSemanticsNode().boundsInRoot.top

        val decor = composeRule.activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decor)
        val statusTopPx = insets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top
            ?: error("No window insets available in test activity")

        assertTrue(
            "Setup logo top ($logoTopPx px) overlaps the status bar (inset $statusTopPx px)",
            logoTopPx >= statusTopPx
        )
    }
}
