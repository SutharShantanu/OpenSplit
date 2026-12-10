package com.opensplit.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialNegative
import com.opensplit.ui.theme.financialNeutral
import com.opensplit.ui.theme.monoText
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun getBalanceColor(amount: Double, isSpendTotal: Boolean = false): Color {
    val scheme = MaterialTheme.colorScheme
    return if (isSpendTotal) {
        scheme.primary
    } else if (amount > 0.01) {
        scheme.financialPositive
    } else if (amount < -0.01) {
        scheme.financialNegative
    } else {
        scheme.financialNeutral
    }
}

@Composable
fun AnimatedAmountText(
    amount: Double,
    currency: String = "₹",
    isSpendTotal: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.displayLarge,
    modifier: Modifier = Modifier
) {
    val reduceMotion = com.opensplit.ui.theme.LocalReduceMotion.current
    val animatedAmount by animateFloatAsState(
        targetValue = amount.toFloat(),
        animationSpec = if (reduceMotion) androidx.compose.animation.core.snap()
        else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "AmountAnimation"
    )

    val color = getBalanceColor(amount, isSpendTotal)
    val symbol = com.opensplit.util.CurrencyFormatter.getCurrencySymbol(currency)
    val formattedNumber = com.opensplit.util.CurrencyFormatter.format(
        abs(animatedAmount.toDouble()),
        currencyCode = currency,
        showSymbol = false
    )

    val sign = if (isSpendTotal) {
        ""
    } else if (amount > 0.01) {
        "+"
    } else if (amount < -0.01) {
        "-"
    } else {
        ""
    }

    val textToDisplay = "$sign$formattedNumber"
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val allowWrap = fontScale >= 1.3f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = MoneyFontFamily,
                color = color
            ),
            modifier = Modifier.padding(end = 4.dp)
        )

        Text(
            text = textToDisplay,
            style = textStyle.copy(
                fontSize = if (allowWrap) (textStyle.fontSize.value * 0.9f).sp else textStyle.fontSize,
                fontWeight = FontWeight.Bold,
                fontFamily = MoneyFontFamily,
                color = color
            ),
            maxLines = if (allowWrap) 2 else 1,
            softWrap = allowWrap,
            overflow = if (allowWrap) androidx.compose.ui.text.style.TextOverflow.Clip else androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroBalanceCard(
    amount: Double,
    currency: String = "$",
    youAreOwed: Double = 0.0,
    youOwe: Double = 0.0,
    title: String? = null,
    subtitle: String? = null,
    isSpendTotal: Boolean = false,
    onOwedToYouClick: (() -> Unit)? = null,
    onYouOweClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hasObligations = youAreOwed > 0.01 || youOwe > 0.01
    val cardTitle = title ?: when {
        isSpendTotal -> "Total expenditure"
        hasObligations || !subtitle.isNullOrEmpty() -> "Net balance · $currency"
        else -> "All settled up"
    }

    val displayAmount = if (isSpendTotal) amount else abs(amount)
    val symbol = com.opensplit.util.CurrencyFormatter.getCurrencySymbol(currency)

    val glowColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val r = 110.dp.toPx()
                    val c = Offset(size.width - 28.dp.toPx(), 24.dp.toPx())
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glowColor, Color.Transparent),
                            center = c,
                            radius = r
                        ),
                        radius = r,
                        center = c
                    )
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = cardTitle,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!isSpendTotal) {
                        val statusLabel = when {
                            amount > 0.01 -> "Net positive"
                            amount < -0.01 -> "Net owed"
                            hasObligations -> "Offsetting"
                            else -> "Settled"
                        }
                        StatusBadge(
                            label = statusLabel,
                            containerColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Large Hero Amount (tabular M3 Expressive DigitRoll, auto-sized to prevent clipping)
                val heroFormatted = buildString {
                    if (!isSpendTotal && amount < -0.01) append("−")
                    append(symbol)
                    append(com.opensplit.util.CurrencyFormatter.format(displayAmount, currencyCode = currency, showSymbol = false))
                }
                val heroFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val heroBaseStyle = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = MoneyFontFamily
                )
                DigitRoll(
                    text = heroFormatted,
                    style = if (heroFontScale >= 1.3f) heroBaseStyle.copy(fontSize = (heroBaseStyle.fontSize.value * 0.85f).sp) else heroBaseStyle,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentDescription = "$cardTitle $heroFormatted",
                    modifier = Modifier.fillMaxWidth()
                )

                if (!subtitle.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                        )
                    )
                }

                if (!isSpendTotal && hasObligations) {
                    Spacer(modifier = Modifier.height(16.dp))

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        if (maxWidth < 290.dp || heroFontScale >= 1.4f) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HeroBreakdownTile(
                                    label = "You are owed",
                                    amountFormatted = com.opensplit.util.CurrencyFormatter.format(youAreOwed, currency),
                                    icon = OpenSplitIcons.ArrowDownward,
                                    onClick = onOwedToYouClick,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                HeroBreakdownTile(
                                    label = "You owe",
                                    amountFormatted = com.opensplit.util.CurrencyFormatter.format(youOwe, currency),
                                    icon = OpenSplitIcons.ArrowUpward,
                                    onClick = onYouOweClick,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HeroBreakdownTile(
                                    label = "You are owed",
                                    amountFormatted = com.opensplit.util.CurrencyFormatter.format(youAreOwed, currency),
                                    icon = OpenSplitIcons.ArrowDownward,
                                    onClick = onOwedToYouClick,
                                    modifier = Modifier.weight(1f)
                                )
                                HeroBreakdownTile(
                                    label = "You owe",
                                    amountFormatted = com.opensplit.util.CurrencyFormatter.format(youOwe, currency),
                                    icon = OpenSplitIcons.ArrowUpward,
                                    onClick = onYouOweClick,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    val totalSum = (youAreOwed + youOwe).toFloat()
                    val owedRatio = if (totalSum > 0.001f) (youAreOwed.toFloat() / totalSum).coerceIn(0f, 1f) else 0.5f
                    val owedPct = if (totalSum > 0.001f) ((youAreOwed / (youAreOwed + youOwe)) * 100.0).roundToInt() else 50

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Balance mix",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = monoText {
                                appendMono("$owedPct%")
                                append(" owed to you")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))

                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    LinearWavyProgressIndicator(
                        progress = { owedRatio },
                        amplitude = { 1f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    current = owedRatio,
                                    range = 0f..1f
                                )
                            },
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.24f),
                        stopSize = 0.dp
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroBreakdownTile(
    label: String,
    amountFormatted: String,
    icon: Symbol,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.11f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
            .defaultMinSize(minHeight = 68.dp)
            .semantics { role = Role.Button }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SymbolIcon(
                        symbol = icon,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onClick != null) {
                    SymbolIcon(
                        symbol = OpenSplitIcons.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                    )
                }
            }
            Text(
                text = amountFormatted,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = MoneyFontFamily
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
