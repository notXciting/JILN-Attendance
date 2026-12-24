package ph.jiln.attendance.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Outlined tab-bar icons for unselected tabs. Kept in its own file so the
 * `filled` and `outlined` icon extension imports never clash by name.
 */
internal fun tabIconOutlined(tab: Tab): ImageVector = when (tab) {
    Tab.HOME -> Icons.Outlined.Home
    Tab.MEMBERS -> Icons.Outlined.People
    Tab.ATTENDANCE -> Icons.Outlined.CalendarMonth
    Tab.EXPORT -> Icons.Outlined.FileDownload
    Tab.SETTINGS -> Icons.Outlined.Settings
}
