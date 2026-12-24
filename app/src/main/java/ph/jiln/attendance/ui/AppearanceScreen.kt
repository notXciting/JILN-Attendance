package ph.jiln.attendance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.ThemeMode
import ph.jiln.attendance.data.TabLabelMode
import ph.jiln.attendance.data.TextSizeOption
import ph.jiln.attendance.data.UiSizeOption

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Appearance", onBack = onBack)
        // The preview stays pinned above the options so it is always
        // visible while changing a setting.
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp)
        ) {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Live preview",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Changes apply right away",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                AppearancePreview(tabLabelMode = settings.tabLabelMode)
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Choose an option below. The preview above updates as you change it. Exports and printed sheets stay the same.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OptionCard("Theme") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (mode in ThemeMode.entries) {
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.label) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent)
                        )
                    }
                }
            }

            OptionCard("App text size") {
                Text(
                    "Makes all text in the app bigger or smaller (on top of your phone's font size setting).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (option in TextSizeOption.entries) {
                        FilterChip(
                            selected = settings.textSize == option,
                            onClick = { viewModel.setTextSize(option) },
                            label = { Text(option.label) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent)
                        )
                    }
                }
            }

            OptionCard("UI size") {
                Text(
                    "Makes buttons, cards and spacing bigger or smaller without changing the text size.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (option in UiSizeOption.entries) {
                        FilterChip(
                            selected = settings.uiSize == option,
                            onClick = { viewModel.setUiSize(option) },
                            label = { Text(option.label) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent)
                        )
                    }
                }
            }

            OptionCard("Accent color") {
                Text(
                    "Used for buttons, selected items and highlights. Profile colors and printed sheets are unchanged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (accent in AccentTheme.entries) {
                        FilterChip(
                            selected = settings.accent == accent,
                            onClick = { viewModel.setAccent(accent) },
                            label = { Text(accent.label) },
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(accentSwatch(accent))
                                )
                            },
                            shape = RoundedCornerShape(JilnTokens.PillPercent)
                        )
                    }
                }
            }

            OptionCard("Bottom bar labels") {
                Text(
                    "\"Auto\" shrinks long labels (like Attendance) to fit on one line when your phone uses large text.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (mode in TabLabelMode.entries) {
                        FilterChip(
                            selected = settings.tabLabelMode == mode,
                            onClick = { viewModel.setTabLabelMode(mode) },
                            label = { Text(mode.label) },
                            shape = RoundedCornerShape(JilnTokens.PillPercent)
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = { viewModel.resetAppearance() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Reset appearance", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun OptionCard(title: String, content: @Composable () -> Unit) {
    SettingsCard {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/** Sample row + button + chip + mini bottom bar at the current settings. */
@Composable
private fun AppearancePreview(tabLabelMode: TabLabelMode) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "JM",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Juan Dela Cruz",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2
                )
                Text(
                    "Adult Men · Present",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check, contentDescription = "Present",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {},
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Sample button", fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    "Selected",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
        // Mini bottom bar preview
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            MiniTab(Modifier.weight(1f), tabIcon(Tab.HOME, false), "Home", selected = false, tabLabelMode = tabLabelMode)
            MiniTab(Modifier.weight(1f), tabIcon(Tab.MEMBERS, false), "Members", selected = false, tabLabelMode = tabLabelMode)
            MiniTab(Modifier.weight(1f), tabIcon(Tab.ATTENDANCE, true), "Attendance", selected = true, tabLabelMode = tabLabelMode)
            MiniTab(Modifier.weight(1f), tabIcon(Tab.EXPORT, false), "Export", selected = false, tabLabelMode = tabLabelMode)
            MiniTab(Modifier.weight(1f), tabIcon(Tab.SETTINGS, false), "Settings", selected = false, tabLabelMode = tabLabelMode)
        }
    }
}

@Composable
private fun MiniTab(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    tabLabelMode: TabLabelMode = TabLabelMode.AUTO
) {
    val color = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer
                    else Color.Transparent
                )
                .padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(20.dp))
        }
        if (tabLabelMode != TabLabelMode.ICONS_ONLY) {
            FittedTabLabel(
                text = label,
                autoFit = tabLabelMode == TabLabelMode.AUTO,
                color = color
            )
        }
    }
}


private fun accentSwatch(accent: AccentTheme): Color = when (accent) {
    AccentTheme.NAVY_GOLD -> JilnColors.Navy
    AccentTheme.ROYAL_BLUE -> Color(0xFF1E40AF)
    AccentTheme.FOREST -> Color(0xFF166534)
    AccentTheme.BURGUNDY -> Color(0xFF991B1B)
}
