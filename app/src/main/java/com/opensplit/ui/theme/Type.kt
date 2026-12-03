package com.opensplit.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.opensplit.R

/**
 * Google Sans Flex (OFL, third_party/google-sans-flex), bundled as one variable font subset to
 * Latin + currency symbols. Each weight is an instance of the same file; API 24-25 can't apply
 * variations and falls back to the regular instance.
 */
private const val RoundedSansFlexRond = 100f

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun flex(weight: FontWeight, width: Float = 100f, round: Float = RoundedSansFlexRond) = Font(
    R.font.google_sans_flex,
    weight = weight,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight.weight),
        FontVariation.width(width),
        FontVariation.Setting("ROND", round)
    )
)

private val weights = listOf(
    FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold
)

val AppFontFamily = FontFamily(weights.map { flex(it) })

/** Slightly wider cut for big screen titles and hero numbers with Pixel roundness. */
val DisplayFontFamily = FontFamily(weights.map { flex(it, width = 112f) })

/** Wider optical variation cut for display-scale titles and numbers without geometric distortion. */
val DisplayWideFontFamily = FontFamily(weights.map { flex(it, width = 125f) })

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun mono(weight: FontWeight) = Font(
    R.font.jetbrains_mono,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

/** JetBrains Mono (OFL, third_party/jetbrains-mono): variable weight, fixed-width digits. */
val MonoFontFamily = FontFamily(weights.map { mono(it) })

/** Amounts always use the mono family so digits line up, whatever base font the user picks. */
val MoneyFontFamily = MonoFontFamily

/**
 * Pixel-style expanded display typography for hero numbers, balance headers, and dashboard titles.
 * Uses native variable font optical width axes instead of synthetic geometric distortion.
 */
val ExpTitleTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = DisplayWideFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 54.sp,
        letterSpacing = (-0.02).em,
        lineHeight = 58.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)
    ),
    displayMedium = TextStyle(
        fontFamily = DisplayWideFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        letterSpacing = (-0.02).em,
        lineHeight = 46.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)
    ),
    titleLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        letterSpacing = (-0.01).em,
        lineHeight = 30.sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false)
    )
)

private fun style(
    family: FontFamily,
    weight: FontWeight,
    size: Int,
    line: Int,
    tracking: Double = 0.0
) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp
)

val Typography = Typography(
    displayLarge = style(DisplayFontFamily, FontWeight.Normal, 57, 64, -0.2),
    displayMedium = style(DisplayFontFamily, FontWeight.Normal, 45, 52, 0.0),
    displaySmall = style(DisplayFontFamily, FontWeight.Normal, 36, 44, 0.0),
    headlineLarge = style(DisplayFontFamily, FontWeight.Normal, 32, 40, 0.0),
    headlineMedium = style(DisplayFontFamily, FontWeight.Normal, 28, 36, 0.0),
    headlineSmall = style(AppFontFamily, FontWeight.Normal, 24, 32, 0.0),
    titleLarge = style(AppFontFamily, FontWeight.Normal, 22, 28, 0.0),
    titleMedium = style(AppFontFamily, FontWeight.Medium, 16, 24, 0.15),
    titleSmall = style(AppFontFamily, FontWeight.Medium, 14, 20, 0.1),
    bodyLarge = style(AppFontFamily, FontWeight.Normal, 16, 24, 0.5),
    bodyMedium = style(AppFontFamily, FontWeight.Normal, 14, 20, 0.25),
    bodySmall = style(AppFontFamily, FontWeight.Normal, 12, 16, 0.4),
    labelLarge = style(AppFontFamily, FontWeight.Medium, 14, 20, 0.1),
    labelMedium = style(AppFontFamily, FontWeight.Medium, 12, 16, 0.5),
    labelSmall = style(AppFontFamily, FontWeight.Medium, 11, 16, 0.5),
    displayLargeEmphasized = style(DisplayFontFamily, FontWeight.Medium, 57, 64, 0.0),
    displayMediumEmphasized = style(DisplayFontFamily, FontWeight.Medium, 45, 52, 0.0),
    displaySmallEmphasized = style(DisplayFontFamily, FontWeight.Medium, 36, 44, 0.0),
    headlineLargeEmphasized = style(DisplayFontFamily, FontWeight.Medium, 32, 40, 0.0),
    headlineMediumEmphasized = style(DisplayFontFamily, FontWeight.Medium, 28, 36, 0.0),
    headlineSmallEmphasized = style(AppFontFamily, FontWeight.Medium, 24, 32, 0.0),
    titleLargeEmphasized = style(AppFontFamily, FontWeight.Medium, 22, 28, 0.0),
    titleMediumEmphasized = style(AppFontFamily, FontWeight.Bold, 16, 24, 0.15),
    titleSmallEmphasized = style(AppFontFamily, FontWeight.Bold, 14, 20, 0.1),
    bodyLargeEmphasized = style(AppFontFamily, FontWeight.Medium, 16, 24, 0.15),
    bodyMediumEmphasized = style(AppFontFamily, FontWeight.Medium, 14, 20, 0.25),
    bodySmallEmphasized = style(AppFontFamily, FontWeight.Medium, 12, 16, 0.4),
    labelLargeEmphasized = style(AppFontFamily, FontWeight.Bold, 14, 20, 0.1),
    labelMediumEmphasized = style(AppFontFamily, FontWeight.Bold, 12, 16, 0.5),
    labelSmallEmphasized = style(AppFontFamily, FontWeight.Bold, 11, 16, 0.5)
)

/** Key, label, family for available base typography. Words stay in Google Sans Flex; numbers/amounts use [MoneyFontFamily]. */
val FontChoices: List<Triple<String, String, FontFamily>> by lazy {
    listOf(
        Triple("default", "Google Sans Flex", AppFontFamily)
    )
}

/**
 * Always returns the [Google Sans Flex] [Typography] so prose and labels never switch to mono.
 * Amounts and numeric values apply [MoneyFontFamily] directly via [monoText] / [appendMono].
 */
fun openSplitTypography(@Suppress("UNUSED_PARAMETER") font: String): androidx.compose.material3.Typography =
    Typography

private val NUMERIC_TOKEN_REGEX = Regex("\\d+(?:[.,]\\d+)*%?")
private val CURRENCY_AMOUNT_REGEX = Regex("[+\\-−]?[₹$€£¥₩]\\s?\\d[\\d,]*(?:\\.\\d+)?")

/** Receiver scope for [monoText] so mixed prose/numeric labels only apply mono to numeric runs. */
@JvmInline
value class MonoTextScope(val builder: AnnotatedString.Builder) {
    fun append(text: String) {
        builder.append(text)
    }

    fun append(text: AnnotatedString) {
        builder.append(text)
    }

    /** Appends [text] using [MoneyFontFamily] for numeric values and monetary amounts. */
    fun appendMono(text: String) {
        builder.withStyle(SpanStyle(fontFamily = MoneyFontFamily)) {
            append(text)
        }
    }

    /**
     * Appends [text] while styling only embedded numeric values (e.g. versions, sizes, counts,
     * percentages) with [MoneyFontFamily]. Surrounding prose stays in the body font.
     */
    fun appendNumericTokens(text: String) {
        appendMatches(text, NUMERIC_TOKEN_REGEX)
    }

    /**
     * Appends [text] while styling only embedded currency amounts (e.g. `₹2,400.00`, `$18.00`),
     * leaving surrounding prose and group/expense names (e.g. `Apartment 4B`) in the body font.
     */
    fun appendCurrencyAmounts(text: String) {
        appendMatches(text, CURRENCY_AMOUNT_REGEX)
    }

    private fun appendMatches(text: String, regex: Regex) {
        var cursor = 0
        for (match in regex.findAll(text)) {
            if (match.range.first > cursor) builder.append(text.substring(cursor, match.range.first))
            appendMono(match.value)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) builder.append(text.substring(cursor))
    }
}

/** Builds mixed prose + numeric text where only [MonoTextScope.appendMono] spans use [MoneyFontFamily]. */
inline fun monoText(block: MonoTextScope.() -> Unit): AnnotatedString =
    buildAnnotatedString { MonoTextScope(this).block() }
