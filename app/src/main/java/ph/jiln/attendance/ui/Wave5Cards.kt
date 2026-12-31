package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Slim banner over Home while the optional sample data is on (5.5). Everything
 * the demo creates is tagged DEMO, so Remove clears it in one tap and leaves
 * the church's real records untouched.
 */
@Composable
fun DemoBanner(active: Boolean, onRemove: () -> Unit) {
    if (!active) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Sample data is on",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                "This is DEMO data, not your church's real records.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        TextButton(onClick = onRemove) {
            Text("Remove", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** How to add the home-screen widget (5.2). */
@Composable
fun WidgetInfoCard() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Put \"This service\" on your home screen: touch and hold an empty spot on the home screen, tap Widgets, find JILN Attendance (This service) and place it.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            "It shows this service's count and the next gathering. It reads only the copy kept on this phone and never uses the internet. Tap it to open Attendance.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Export diagnostics (redacted ZIP shared by hand) — 5.5. */
@Composable
fun DiagnosticsCard(onExport: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "A small ZIP with the app version, device model, record counts, last backup details and recent local errors. It never includes member names, phone numbers, notes or QR tokens, and it is never uploaded — you share it yourself.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        JilnSecondaryButton(
            text = "Export diagnostics",
            icon = Icons.Filled.Info,
            onClick = onExport,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
