package com.khorchika.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.khorchika.app.Currency
import com.khorchika.app.R

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B6E4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBDC),
    onPrimaryContainer = Color(0xFF00301F),
    secondaryContainer = Color(0xFFD9E8DF),
    onSecondaryContainer = Color(0xFF11231A),
    background = Color(0xFFF3F6F3),
    onBackground = Color(0xFF151A17),
    surface = Color(0xFFF3F6F3),
    onSurface = Color(0xFF151A17),
    surfaceVariant = Color(0xFFDEE5DF),
    onSurfaceVariant = Color(0xFF56615A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFE9EEEA),
    surfaceContainerHighest = Color(0xFFE2E9E3),
    outline = Color(0xFF76807A),
    outlineVariant = Color(0xFFDCE3DE),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF82D6B0),
    onPrimary = Color(0xFF003826),
    primaryContainer = Color(0xFF0B4F39),
    onPrimaryContainer = Color(0xFFCDEBDC),
    secondaryContainer = Color(0xFF2F4037),
    onSecondaryContainer = Color(0xFFD9E8DF),
    background = Color(0xFF0E1210),
    onBackground = Color(0xFFE4E8E5),
    surface = Color(0xFF0E1210),
    onSurface = Color(0xFFE4E8E5),
    surfaceVariant = Color(0xFF3F4943),
    onSurfaceVariant = Color(0xFFA9B4AD),
    surfaceContainerLowest = Color(0xFF191E1B),
    surfaceContainerLow = Color(0xFF191E1B),
    surfaceContainer = Color(0xFF161B18),
    surfaceContainerHigh = Color(0xFF262C29),
    surfaceContainerHighest = Color(0xFF323834),
    outline = Color(0xFF89938C),
    outlineVariant = Color(0xFF333B36),
)

/** Chart series colours, checked for colour-blind separation and contrast on each theme's surface. */
data class ChartColors(val income: Color, val expense: Color, val warning: Color, val series: List<Color>)

/** Eight category colours, in an order where neighbours stay distinct for colour-blind readers. */
private val lightSeries = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2, 0xFFEC4647).map(::Color)
private val darkSeries = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF, 0xFFEB6263).map(::Color)

/** The deep green card that carries each screen's most important figure. */
object Hero {
    val top = Color(0xFF0F6249)
    val bottom = Color(0xFF07382A)
    val content = Color.White
    val muted = Color(0xFFB5D6C8)
    val accent = Color(0xFF7FE0B6)
    val alert = Color(0xFFFFB59F)
    val overlay = Color.White.copy(alpha = 0.12f)
}

/** What the user picked in settings. */
enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** The colours of either theme, for previews of the one not in use. */
fun colorsFor(dark: Boolean) = if (dark) DarkColors else LightColors

val LocalChartColors = staticCompositionLocalOf<ChartColors> { error("KhorchikaTheme missing") }
/** Whether the app is dark right now, which the user can set apart from the system. */
val LocalDark = staticCompositionLocalOf { false }
val LocalCurrency = staticCompositionLocalOf { Currency.BDT }

/** Anek Bangla draws Latin, Bangla and the taka sign as one family. */
@OptIn(ExperimentalTextApi::class)
private val Anek = FontFamily(
    listOf(400, 500, 600, 700).map {
        Font(R.font.anek_bangla, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

private fun style(size: Int, line: Int, weight: Int, tabular: Boolean = true) = TextStyle(
    fontFamily = Anek,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
    // Equal-width digits keep columns of amounts aligned.
    fontFeatureSettings = if (tabular) "tnum" else null,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

private val AppTypography = Typography(
    displayMedium = style(48, 56, 600, tabular = false),
    displaySmall = style(40, 46, 600),
    headlineLarge = style(34, 40, 600, tabular = false),
    headlineMedium = style(28, 34, 600, tabular = false),
    headlineSmall = style(24, 30, 600, tabular = false),
    titleLarge = style(22, 28, 600, tabular = false),
    titleMedium = style(17, 23, 600),
    titleSmall = style(15, 20, 600),
    bodyLarge = style(17, 23, 500),
    bodyMedium = style(15, 20, 400),
    bodySmall = style(13, 18, 400),
    labelLarge = style(15, 20, 600),
    labelMedium = style(13, 17, 500),
    labelSmall = style(12, 16, 500),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun KhorchikaTheme(currency: Currency, dark: Boolean, content: @Composable () -> Unit) {
    val chart = if (dark) {
        ChartColors(income = Color(0xFF3987E5), expense = Color(0xFFD95926), warning = Color(0xFFE0A030), series = darkSeries)
    } else {
        ChartColors(income = Color(0xFF2A78D6), expense = Color(0xFFEB6834), warning = Color(0xFFB87400), series = lightSeries)
    }
    MaterialTheme(colorsFor(dark), AppShapes, AppTypography) {
        CompositionLocalProvider(LocalChartColors provides chart, LocalCurrency provides currency, LocalDark provides dark, content = content)
    }
}
