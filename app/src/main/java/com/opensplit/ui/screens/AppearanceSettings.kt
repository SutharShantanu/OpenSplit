package com.opensplit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opensplit.ui.components.SettingsGroupCard
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.components.responsiveContentWidth
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.Symbol

/* =========================================================================================
 * SUB-SCREEN: APPEARANCE & THEME (SYSTEM, LIGHT, DARK)
 * Responsive across phone and tablet / wide screens.
 * ========================================================================================= */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsSubScreen(
    theme: String,
    onThemeChange: (String) -> Unit,
    font: String,
    onFontChange: (String) -> Unit,
    dynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    reduceMotion: Boolean,
    onReduceMotionChange: (Boolean) -> Unit,
    haptics: Boolean,
    onHapticsChange: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val configuration = LocalConfiguration.current

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .responsiveContentWidth(maxWidth = 1040.dp)
        ) {
            androidx.compose.material3.TopAppBar(
                title = {
                    Text(
                        text = "Appearance & Theme",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    com.opensplit.ui.components.RoundBackButton(onClick = onBack)
                },
                windowInsets = WindowInsets(0, 0, 0, 0)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .responsiveContentWidth(maxWidth = 640.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    ThemeModeSelectionCard(
                        theme = theme,
                        onThemeChange = onThemeChange
                    )
                }
                item {
                    SettingsGroupCard(title = "Colour", icon = OpenSplitIcons.AutoAwesome) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            SettingsSwitchRow(
                                title = "Wallpaper colours",
                                subtitle = "Match your wallpaper. Off uses the OpenSplit green palette.",
                                checked = dynamicColor,
                                onCheckedChange = onDynamicColorChange
                            )
                        }
                    }
                }
                item {
                    SettingsGroupCard(title = "Accessibility", icon = OpenSplitIcons.Account) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "Text size follows your phone's font size setting. Numbers and amounts use fixed-width digits.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                            SettingsSwitchRow(
                                title = "Haptic feedback",
                                subtitle = "Vibrate on tab changes, swipes and confirmations.",
                                checked = haptics,
                                onCheckedChange = onHapticsChange
                            )
                            SettingsSwitchRow(
                                title = "Reduce motion",
                                subtitle = "Skip transitions and animations. Also on when system animations are off.",
                                checked = reduceMotion,
                                onCheckedChange = onReduceMotionChange
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A full-row switch: the whole row toggles, and TalkBack reads it as one switch. */
@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        com.opensplit.ui.components.AppSwitch(
            checked = checked,
            onCheckedChange = null
        )
    }
}

/* =========================================================================================
 * 2. THEME MODE SELECTOR (SYSTEM, LIGHT, DARK)
 * ========================================================================================= */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeModeSelectionCard(
    theme: String,
    onThemeChange: (String) -> Unit
) {
    SettingsGroupCard(title = "Theme mode", icon = OpenSplitIcons.Palette) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Choose how OpenSplit responds to light and dark environments.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Connected button group: one choice, shape morphs on selection.
            val modes = listOf("system", "light", "dark")
            com.opensplit.ui.components.ConnectedChoiceGroup(
                options = listOf("System", "Light", "Dark"),
                icons = listOf(OpenSplitIcons.AutoAwesome, OpenSplitIcons.WbSunny, OpenSplitIcons.DarkMode),
                selectedIndex = modes.indexOf(theme).coerceAtLeast(0),
                onSelect = { onThemeChange(modes[it]) }
            )
        }
    }
}
