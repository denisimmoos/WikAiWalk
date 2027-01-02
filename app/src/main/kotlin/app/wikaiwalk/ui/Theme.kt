package app.wikaiwalk.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wikaiwalk.R

/** All colours of the app. Every screen takes them from here or from the [WikAiWalkTheme]. */
object Brand {
    val Text = Color(0xFF10252F)
    val SecondText = Color(0xFF4B5A70)
    val Navy = Color(0xFF16204A)

    /** The one thing to do next, and the starred places. */
    val Yellow = Color(0xFFFFC933)
    val YellowSoft = Color(0xFFFFF3D1)

    /** Global settings, the microphone and everything that is lost after a tap. */
    val Red = Color(0xFFD8321F)
    /** As light as it can be for a white symbol. */
    val Emergency = Color(0xFFEE5F5B)
    val RedSoft = Color(0xFFFDEEEB)
    val RedText = Color(0xFFB3261A)

    /** The sights, the way walked and what is chosen. */
    val Blue = Color(0xFF1667E0)
    val BlueSoft = Color(0xFFE9F1FE)
    val BlueText = Color(0xFF1257C0)

    /** The dot that shows where the user is. Lighter than the pins of the sights. */
    val You = Color(0xFF2B8CFF)

    /** The profiles, and what is saved. */
    val Green = Color(0xFF17803F)
    val GreenSoft = Color(0xFFE7F5EC)

    /** Only for the sign of the toilets, as it is black and white everywhere. */
    val Black = Color(0xFF111111)

    val Card = Color(0xFFF7F8FB)
    val Bubble = Color(0xFFF0F3F9)
    val Close = Color(0xFFF4F6FA)
    val Grip = Color(0xFFAAB3C5)
    val Line = Color(0xFFEDF0F5)

    /** The steps that are still to come. */
    val Track = Color(0xFFE6EAF2)
    val FieldBorder = Color(0xFF8792A8)
    val AskOpen = Color(0xFFDFE7FB)
    val Shade = Navy.copy(alpha = 0.35f)

    /** Around a photo that fills the screen. */
    val Dark = Color(0xFF0B1020)
    val DarkButton = Color(0xFF222B45)
    val DarkText = Color(0xFFC3CBDC)
}

private val colors = lightColorScheme(
    primary = Brand.BlueText,
    onPrimary = Color.White,
    primaryContainer = Brand.BlueSoft,
    onPrimaryContainer = Brand.BlueText,
    secondary = Brand.Navy,
    onSecondary = Color.White,
    secondaryContainer = Brand.Yellow,
    onSecondaryContainer = Brand.Navy,
    tertiary = Brand.Green,
    onTertiary = Color.White,
    background = Color.White,
    onBackground = Brand.Text,
    surface = Color.White,
    onSurface = Brand.Text,
    surfaceVariant = Brand.Bubble,
    onSurfaceVariant = Brand.SecondText,
    surfaceTint = Color.White,
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Brand.Bubble,
    inverseSurface = Brand.Navy,
    inverseOnSurface = Color.White,
    outline = Brand.FieldBorder,
    outlineVariant = Brand.Line,
    error = Brand.RedText,
    onError = Color.White,
    errorContainer = Brand.RedSoft,
    onErrorContainer = Brand.RedText,
    scrim = Brand.Navy,
)

/** One file holds every weight. */
@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: FontWeight) =
    Font(R.font.figtree, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val Figtree = FontFamily(figtree(FontWeight.Normal), figtree(FontWeight.SemiBold))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Figtree, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val typography = Typography().let {
    Typography(
        displayLarge = it.displayLarge.copy(fontFamily = Figtree),
        displayMedium = it.displayMedium.copy(fontFamily = Figtree),
        displaySmall = it.displaySmall.copy(fontFamily = Figtree),
        headlineLarge = style(28, 34, FontWeight.SemiBold),
        headlineMedium = style(26, 32, FontWeight.SemiBold),
        headlineSmall = style(22, 28, FontWeight.SemiBold),
        titleLarge = style(24, 30, FontWeight.SemiBold),
        titleMedium = style(17, 23, FontWeight.SemiBold),
        titleSmall = style(15, 20, FontWeight.SemiBold),
        bodyLarge = style(16, 23),
        bodyMedium = style(15, 21),
        bodySmall = style(14, 19),
        labelLarge = style(15, 20, FontWeight.SemiBold),
        labelMedium = style(13, 16, FontWeight.SemiBold),
        labelSmall = style(12, 14, FontWeight.SemiBold),
    )
}

/** For what is drawn outside of a screen. */
internal val labelStyle: TextStyle = typography.labelMedium

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Always light, as Denis wants it, also when the phone is dark. */
@Composable
fun WikAiWalkTheme(content: @Composable () -> Unit) = MaterialTheme(colors, typography = typography, shapes = shapes, content = content)
