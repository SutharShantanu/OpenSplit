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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialNegative
import com.opensplit.ui.theme.financialNeutral
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import kotlin.math.abs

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
    val cardTitle = title ?: when {
        isSpendTotal -> "Total expenditure"
        amount > 0.01 -> "You are owed in total"
        amount < -0.01 -> "You owe in total"
        else -> "All settled up"
    }

    val displayAmount = if (isSpendTotal) amount else abs(amount)
    val symbol = com.opensplit.util.CurrencyFormatter.getCurrencySymbol(currency)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // Label
            Text(
                text = cardTitle,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Large Hero Amount (tabular M3 Expressive DigitRoll)
            val heroFormatted = "$symbol${com.opensplit.util.CurrencyFormatter.format(displayAmount, currencyCode = currency, showSymbol = false)}"
            val heroFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val heroBaseStyle = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Bold,
                fontFamily = MoneyFontFamily
            )
            DigitRoll(
                text = heroFormatted,
                style = if (heroFontScale >= 1.3f) heroBaseStyle.copy(fontSize = (heroBaseStyle.fontSize.value * 0.85f).sp) else heroBaseStyle,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                contentDescription = "$cardTitle $heroFormatted"
            )

            if (!isSpendTotal && (youAreOwed > 0.01 || youOwe > 0.01)) {
                Spacer(modifier = Modifier.height(18.dp))

                // Row 1: You are owed
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(androidx.compose.material3.MaterialTheme.shapes.small)
                        .clickable(
                            enabled = onOwedToYouClick != null,
                            role = Role.Button
                        ) { onOwedToYouClick?.invoke() }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SymbolIcon(
                            symbol = OpenSplitIcons.ArrowDownward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "You are owed",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                fontWeight = FontWeight.Normal
                            )
                        )
                    }
                    Text(
                        text = com.opensplit.util.CurrencyFormatter.format(youAreOwed, currency),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = MoneyFontFamily,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Row 2: You owe
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(androidx.compose.material3.MaterialTheme.shapes.small)
                        .clickable(
                            enabled = onYouOweClick != null,
                            role = Role.Button
                        ) { onYouOweClick?.invoke() }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SymbolIcon(
                            symbol = OpenSplitIcons.ArrowUpward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "You owe",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                fontWeight = FontWeight.Normal
                            )
                        )
                    }
                    Text(
                        text = com.opensplit.util.CurrencyFormatter.format(youOwe, currency),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = MoneyFontFamily,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Ratio Progress Bar (M3 Expressive Wavy Indicator with accessible semantics)
                val totalSum = (youAreOwed + youOwe).toFloat()
                val owedRatio = if (totalSum > 0.001f) (youAreOwed.toFloat() / totalSum).coerceIn(0.04f, 0.96f) else 0.5f

                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                LinearWavyProgressIndicator(
                    progress = { owedRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                current = owedRatio,
                                range = 0f..1f
                            )
                        },
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.24f)
                )
            } else if (!subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
