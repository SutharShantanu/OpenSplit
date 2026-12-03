package com.opensplit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.Symbol

/** A preset group avatar: a Material Symbol on a tinted category color. */
data class GroupAvatarPreset(val key: String, val symbol: Symbol, val color: Color)

object GroupAvatarPresets {
    private val categoryPalette: List<Color> = listOf(
        OpenSplitTokens.CategoryFood, OpenSplitTokens.CategoryTransport, OpenSplitTokens.CategoryBills,
        OpenSplitTokens.CategoryShopping, OpenSplitTokens.CategoryRent, OpenSplitTokens.CategoryHealth,
        OpenSplitTokens.CategoryTravel, OpenSplitTokens.CategoryEntertainment, OpenSplitTokens.CategoryEducation,
        OpenSplitTokens.CategoryGroceries, OpenSplitTokens.CategoryCoffee, OpenSplitTokens.CategoryDrinks,
        OpenSplitTokens.CategoryGifts, OpenSplitTokens.CategoryFitness, OpenSplitTokens.CategorySubscriptions,
        OpenSplitTokens.CategoryPets
    )

    val all: List<GroupAvatarPreset> = listOf(
        "travel" to OpenSplitIcons.CategoryTravel,
        "home" to OpenSplitIcons.CategoryRent,
        "food" to OpenSplitIcons.CategoryFood,
        "party" to OpenSplitIcons.Celebration,
        "work" to OpenSplitIcons.Payments,
        "school" to OpenSplitIcons.CategoryEducation,
        "beach" to OpenSplitIcons.WbSunny,
        "gaming" to OpenSplitIcons.Star,
        "car" to OpenSplitIcons.CategoryTransport,
        "movie" to OpenSplitIcons.CategoryEntertainment,
        "sports" to OpenSplitIcons.CategoryFitness,
        "pets" to OpenSplitIcons.CategoryPets,
        "music" to OpenSplitIcons.AutoAwesome,
        "books" to OpenSplitIcons.Description,
        "coffee" to OpenSplitIcons.CategoryCoffee,
        "shopping" to OpenSplitIcons.CategoryShopping,
        "money" to OpenSplitIcons.Wallet,
        "birthday" to OpenSplitIcons.CategoryGifts,
        "fitness" to OpenSplitIcons.CategoryHealth,
        "world" to OpenSplitIcons.Public
    ).mapIndexed { index, (key, symbol) ->
        GroupAvatarPreset(key, symbol, categoryPalette[index % categoryPalette.size])
    }

    fun find(key: String?): GroupAvatarPreset? = all.firstOrNull { it.key == key }
}

private fun GroupAvatarPreset.tintColors(isDark: Boolean): Pair<Color, Color> =
    if (isDark) {
        val fg = Color(ColorUtils.blendARGB(color.toArgb(), android.graphics.Color.WHITE, 0.42f))
        color.copy(alpha = 0.28f) to fg
    } else {
        val fg = Color(ColorUtils.blendARGB(color.toArgb(), android.graphics.Color.BLACK, 0.45f))
        color.copy(alpha = 0.16f) to fg
    }

/** Renders a group's avatar: the picked preset if set, otherwise the group name's first letter. */
@Composable
fun GroupAvatar(
    name: String,
    avatarKey: String?,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val preset = GroupAvatarPresets.find(avatarKey)
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val colors = preset?.tintColors(isDark)
    ShapeAvatar(
        size = size,
        shape = com.opensplit.ui.theme.ShapeCache.expressiveClover,
        containerColor = colors?.first ?: MaterialTheme.colorScheme.primaryContainer,
        contentColor = colors?.second ?: MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
    ) {
        if (preset != null && colors != null) {
            SymbolIcon(
                symbol = preset.symbol,
                contentDescription = null,
                tint = colors.second,
                modifier = Modifier.size(size * 0.50f)
            )
        } else {
            Text(
                text = name.take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

/**
 * Preset avatar picker styled like a photo-picker grid: a bottom sheet of tappable tiles,
 * selecting one applies immediately and closes (no separate confirm step).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupAvatarPickerSheet(
    currentKey: String?,
    aiSuggestedKey: String? = null,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = BottomSheetDefaults.ExpandedShape
    ) {
        Column(
            modifier = Modifier
                .responsiveDialogWidth(maxWidth = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = OpenSplitTokens.SpaceLG)
                .padding(bottom = OpenSplitTokens.SpaceXL),
            verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Choose an avatar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (aiSuggestedKey != null) {
                    val aiPreset = GroupAvatarPresets.find(aiSuggestedKey)
                    if (aiPreset != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                SymbolIcon(
                                    OpenSplitIcons.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "AI pick",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                SymbolIcon(
                                    aiPreset.symbol,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
            val isDarkPicker = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD),
                verticalArrangement = Arrangement.spacedBy(OpenSplitTokens.SpaceMD),
                modifier = Modifier.heightIn(max = 420.dp)
            ) {
                items(GroupAvatarPresets.all) { preset ->
                    val isSelected = preset.key == currentKey
                    val isAiSuggested = preset.key == aiSuggestedKey
                    val (tileBg, tileFg) = preset.tintColors(isDarkPicker)
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(MaterialTheme.shapes.large)
                            .background(tileBg)
                            .then(
                                when {
                                    isSelected -> Modifier.border(2.dp, tileFg, MaterialTheme.shapes.large)
                                    isAiSuggested -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large)
                                    else -> Modifier
                                }
                            )
                            .clickable {
                                onSelect(preset.key)
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        SymbolIcon(
                            symbol = preset.symbol,
                            contentDescription = preset.key,
                            tint = tileFg,
                            modifier = Modifier.size(28.dp)
                        )
                        if (isAiSuggested && !isSelected) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                                SymbolIcon(
                                    OpenSplitIcons.AutoAwesome,
                                    contentDescription = "AI pick",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(14.dp)
                                )
                            }
                        }
                        if (isSelected) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                                SymbolIcon(
                                    OpenSplitIcons.Check,
                                    contentDescription = "Selected",
                                    tint = tileFg,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
