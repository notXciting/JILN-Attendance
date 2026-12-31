package ph.jiln.attendance.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.TabLabelMode
import ph.jiln.attendance.data.TextSizeOption
import ph.jiln.attendance.data.ThemeMode
import ph.jiln.attendance.data.UiSizeOption

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Appearance", onBack = onBack)
        // The preview stays pinned above the options so it is always visible
        // while changing a setting. It lives on its own surface section with
        // padding and a divider below, so the scrolling options never look
        // like they run straight into the preview card.
        Column(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Live preview",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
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
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScreenScrollState("appearance"))
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Exports and printed sheets stay the same.",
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

            OptionCard("Material You") {
                val supportsDynamic = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (supportsDynamic) "Use your wallpaper colors (Android 12+)"
                            else "Needs Android 12 or newer on this phone",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Overrides the accent color above with colors taken from your wallpaper. Exports and printed sheets stay the same.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = settings.useMaterialYou,
                        enabled = supportsDynamic,
                        onCheckedChange = { viewModel.setUseMaterialYou(it) },
                        colors = androidx.compose.material3.SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }

            OptionCard("Custom accent") {
                Text(
                    "Pick any color. Text and buttons are adjusted automatically so they stay readable (4.5:1 contrast).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = settings.customAccentSeed == 0,
                        onClick = { viewModel.setCustomAccentSeed(0) },
                        label = { Text("None") },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                    for (seed in ph.jiln.attendance.data.AccentPalette.PRESETS) {
                        FilterChip(
                            selected = settings.customAccentSeed == ph.jiln.attendance.data.AccentPalette.normalize(seed),
                            onClick = { viewModel.setCustomAccentSeed(seed) },
                            label = { Text("Custom") },
                            leadingIcon = {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(seed))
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

            JilnSecondaryButton(
                text = "Reset appearance",
                icon = Icons.Filled.RestartAlt,
                onClick = { viewModel.resetAppearance() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OptionCard(title: String, content: @Composable () -> Unit) {
    JilnCard {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

/**
 * A compact mock of the app at the current settings: the Home hero, a member
 * row with its profile badge and check, and the bottom bar. Sits on a tonal
 * card so it reads as a preview surface distinct from the option cards.
 */
@Composable
private fun AppearancePreview(tabLabelMode: TabLabelMode) {
    val extras = LocalJilnExtras.current
    JilnCard(tonal = true, padding = 12.dp, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Mini "This Sunday" hero, mirroring the Home card.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(JilnTokens.Radius.lg))
                .background(Brush.verticalGradient(listOf(extras.heroTop, extras.heroBottom)))
                .padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "This Sunday",
                    style = MaterialTheme.typography.titleSmall,
                    color = extras.onHero,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "60%",
                    style = MaterialTheme.typography.labelLarge.tabular(),
                    color = extras.onHero
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                "24 of 40 present",
                style = MaterialTheme.typography.bodySmall,
                color = extras.onHero.copy(alpha = 0.85f)
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { 0.6f },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(JilnTokens.PillPercent)),
                color = extras.heroAccent,
                trackColor = extras.onHero.copy(alpha = 0.22f),
                drawStopIndicator = {}
            )
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(JilnTokens.Radius.md))
                    .background(MaterialTheme.colorScheme.secondary)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Take attendance",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondary,
                    maxLines = 1
                )
            }
        }
        // Sample attendance row: avatar, name, age + profile badge, check.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(JilnTokens.Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "JM",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Juan Dela Cruz",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Age 34",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    ProfileBadge(Profile.YA)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check, contentDescription = "Present sample",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        // Mini bottom bar preview
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(JilnTokens.Radius.lg))
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = 6.dp),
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
                .clip(RoundedCornerShape(JilnTokens.PillPercent))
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
    AccentTheme.BLACK_WHITE -> Color(0xFF111827)
    AccentTheme.TEAL -> Color(0xFF0F766E)
    AccentTheme.PURPLE -> Color(0xFF6B21A8)
    AccentTheme.ROSE -> Color(0xFFBE185D)
}
