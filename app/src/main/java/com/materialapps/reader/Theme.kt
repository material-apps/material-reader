package com.materialapps.reader

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.materialkolor.dynamiccolor.DynamicColor
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeTonalSpot

/** Brand seed (#FFC107, brand yellow): default seed for the non-wallpaper scheme. */
private val Seed = Color(0xFFFFC107)

/** Monochrome seed sentinel (#6F6B72), inlined so the theme needs no settings store. */
private val MonochromeSeedArgb = 0xFF6F6B72.toInt()

/**
 * Builds the app scheme from a user-selected seed with Material Color Utilities' official HCT
 * implementation.
 *
 * [SchemeTonalSpot] is the default Material You variant: calm, low-chroma accents around the
 * seed hue. The monochrome seed ([MonochromeSeedArgb]) instead uses
 * [SchemeMonochrome], which drops chroma entirely and yields a genuine black/white/gray
 * scheme. HCT maps the exact Material 3 tonal steps and stays in gamut, so the previous
 * manual tone/lerp approximation is gone. [contrastLevel] follows the Material contrast scale:
 * 0.0 standard, 0.5 medium, 1.0 high. Wallpaper-based Dynamic Color still comes from the
 * platform on Android 12+; this runs when Dynamic Color is off or unavailable.
 */
private fun schemeFromSeed(seed: Color, dark: Boolean, contrastLevel: Double): ColorScheme {
    val seedArgb = seed.toArgb()
    val scheme = if (seedArgb == MonochromeSeedArgb) {
        SchemeMonochrome(Hct.fromInt(seedArgb), dark, contrastLevel)
    } else {
        SchemeTonalSpot(Hct.fromInt(seedArgb), dark, contrastLevel)
    }
    val colors = MaterialDynamicColors()
    fun role(color: DynamicColor): Color = Color(color.getArgb(scheme))

    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = role(colors.primary()),
        onPrimary = role(colors.onPrimary()),
        primaryContainer = role(colors.primaryContainer()),
        onPrimaryContainer = role(colors.onPrimaryContainer()),
        inversePrimary = role(colors.inversePrimary()),
        secondary = role(colors.secondary()),
        onSecondary = role(colors.onSecondary()),
        secondaryContainer = role(colors.secondaryContainer()),
        onSecondaryContainer = role(colors.onSecondaryContainer()),
        tertiary = role(colors.tertiary()),
        onTertiary = role(colors.onTertiary()),
        tertiaryContainer = role(colors.tertiaryContainer()),
        onTertiaryContainer = role(colors.onTertiaryContainer()),
        error = role(colors.error()),
        onError = role(colors.onError()),
        errorContainer = role(colors.errorContainer()),
        onErrorContainer = role(colors.onErrorContainer()),
        background = role(colors.background()),
        onBackground = role(colors.onBackground()),
        surface = role(colors.surface()),
        onSurface = role(colors.onSurface()),
        surfaceVariant = role(colors.surfaceVariant()),
        onSurfaceVariant = role(colors.onSurfaceVariant()),
        surfaceDim = role(colors.surfaceDim()),
        surfaceBright = role(colors.surfaceBright()),
        surfaceContainerLowest = role(colors.surfaceContainerLowest()),
        surfaceContainerLow = role(colors.surfaceContainerLow()),
        surfaceContainer = role(colors.surfaceContainer()),
        surfaceContainerHigh = role(colors.surfaceContainerHigh()),
        surfaceContainerHighest = role(colors.surfaceContainerHighest()),
        outline = role(colors.outline()),
        outlineVariant = role(colors.outlineVariant()),
        inverseSurface = role(colors.inverseSurface()),
        inverseOnSurface = role(colors.inverseOnSurface()),
        scrim = role(colors.scrim()),
        surfaceTint = role(colors.surfaceTint()),
        primaryFixed = role(colors.primaryFixed()),
        primaryFixedDim = role(colors.primaryFixedDim()),
        onPrimaryFixed = role(colors.onPrimaryFixed()),
        onPrimaryFixedVariant = role(colors.onPrimaryFixedVariant()),
        secondaryFixed = role(colors.secondaryFixed()),
        secondaryFixedDim = role(colors.secondaryFixedDim()),
        onSecondaryFixed = role(colors.onSecondaryFixed()),
        onSecondaryFixedVariant = role(colors.onSecondaryFixedVariant()),
        tertiaryFixed = role(colors.tertiaryFixed()),
        tertiaryFixedDim = role(colors.tertiaryFixedDim()),
        onTertiaryFixed = role(colors.onTertiaryFixed()),
        onTertiaryFixedVariant = role(colors.onTertiaryFixedVariant()),
    )
}

/**
 * Inter ships as one variable font; the system fallback chain covers the
 * scripts the subset drops (CJK, Arabic, ...). Each weight entry reuses the same file and
 * selects a real instance through the `wght` axis instead of a synthetic bold.
 */
val ReaderFontFamily = FontFamily(
    Font(
        R.font.inter_variable,
        weight = FontWeight.Thin,
        variationSettings = FontVariation.Settings(FontVariation.weight(100)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.ExtraLight,
        variationSettings = FontVariation.Settings(FontVariation.weight(200)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Light,
        variationSettings = FontVariation.Settings(FontVariation.weight(300)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(FontVariation.weight(900)),
    ),
)

/**
 * Bold-range instances of Inter. Each entry reuses the same variable file and selects a
 * real instance through the `wght` axis, so bold spans use true 600-900 weights instead
 * of a synthetic bold.
 */
val ReaderBoldFontFamily = FontFamily(
    Font(
        R.font.inter_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800)),
    ),
    Font(
        R.font.inter_variable,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(FontVariation.weight(900)),
    ),
)

/**
 * Warm up Inter in every weight the UI uses once the first frame is on screen, so
 * opening search never pays for a first-time font parse. The measured text is discarded.
 */
@Composable
fun PreloadReaderFont() {
    val measurer = rememberTextMeasurer()
    LaunchedEffect(measurer) {
        withFrameNanos { }
        listOf(
            FontWeight.Normal,
            FontWeight.Medium,
            FontWeight.SemiBold,
            FontWeight.Bold,
        ).forEach { weight ->
            measurer.measure(
                text = "Aa",
                style = TextStyle(
                    fontFamily = ReaderFontFamily,
                    fontWeight = weight,
                    fontSize = 16.sp,
                ),
            )
        }
    }
}

private val BaseTypography = Typography()

/**
 * Inter is mirrored into both halves of the type scale. Material 3.5 adds 15 emphasized
 * styles next to the baseline styles; each defaults to its own heavier Material weight token,
 * so copying only the family keeps those weights intact while putting the whole scale on
 * Inter. Components keep the baseline styles, so selected, action, and headline text
 * opts into the emphasized token explicitly at the call site.
 */
private val ReaderTypography = Typography(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = ReaderFontFamily),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = ReaderFontFamily),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = ReaderFontFamily),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = ReaderFontFamily),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = ReaderFontFamily),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = ReaderFontFamily),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = ReaderFontFamily),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = ReaderFontFamily),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = ReaderFontFamily),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = ReaderFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = ReaderFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = ReaderFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = ReaderFontFamily),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = ReaderFontFamily),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = ReaderFontFamily),
    displayLargeEmphasized = BaseTypography.displayLargeEmphasized.copy(fontFamily = ReaderFontFamily),
    displayMediumEmphasized = BaseTypography.displayMediumEmphasized.copy(fontFamily = ReaderFontFamily),
    displaySmallEmphasized = BaseTypography.displaySmallEmphasized.copy(fontFamily = ReaderFontFamily),
    headlineLargeEmphasized = BaseTypography.headlineLargeEmphasized.copy(fontFamily = ReaderFontFamily),
    headlineMediumEmphasized = BaseTypography.headlineMediumEmphasized.copy(fontFamily = ReaderFontFamily),
    headlineSmallEmphasized = BaseTypography.headlineSmallEmphasized.copy(fontFamily = ReaderFontFamily),
    titleLargeEmphasized = BaseTypography.titleLargeEmphasized.copy(fontFamily = ReaderFontFamily),
    titleMediumEmphasized = BaseTypography.titleMediumEmphasized.copy(fontFamily = ReaderFontFamily),
    titleSmallEmphasized = BaseTypography.titleSmallEmphasized.copy(fontFamily = ReaderFontFamily),
    bodyLargeEmphasized = BaseTypography.bodyLargeEmphasized.copy(fontFamily = ReaderFontFamily),
    bodyMediumEmphasized = BaseTypography.bodyMediumEmphasized.copy(fontFamily = ReaderFontFamily),
    bodySmallEmphasized = BaseTypography.bodySmallEmphasized.copy(fontFamily = ReaderFontFamily),
    labelLargeEmphasized = BaseTypography.labelLargeEmphasized.copy(fontFamily = ReaderFontFamily),
    labelMediumEmphasized = BaseTypography.labelMediumEmphasized.copy(fontFamily = ReaderFontFamily),
    labelSmallEmphasized = BaseTypography.labelSmallEmphasized.copy(fontFamily = ReaderFontFamily),
)

/**
 * App shape scale. All steps follow the M3 Expressive tokens: 4/8/12/16dp for the
 * baseline slots, 20dp large-increased, 28dp extra-large (cards, dialogs), 32dp
 * extra-large-increased, and 48dp extra-extra-large. Components read these through
 * [MaterialTheme.shapes], so cards and dialogs stay on the 28dp extra-large step.
 */
private val ReaderShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

/**
 * M3 Full token. Compose Material3 1.5's [Shapes] exposes the baseline and increased
 * steps but not Full, which is [CircleShape]. Keeping it next to the other scale steps
 * avoids raw 50% radii at call sites (search pill, selected sort row).
 */
val Shapes.full: CornerBasedShape
    get() = CircleShape

/**
 * Bottom-sheet top corners use the 28dp extra-large step only; the bottom edge stays
 * flush with the window. Top-start/top-end keeps the token RTL-safe.
 */
val Shapes.sheetTop: CornerBasedShape
    get() = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * App theme.
 *
 * [contrastLevel] is Material's scheme contrast: 0.0 standard, 0.5 medium, 1.0 high. It only
 * affects the seed-based scheme; Dynamic Color keeps the platform's own contrast handling.
 * Android does not expose a system-wide contrast tri-state on every supported API level, so
 * the theme defaults to standard and callers can pass an explicit level when they have one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    seedColor: Color = Seed,
    contrastLevel: Double = 0.0,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)

        // Dynamic Color unavailable (or disabled): the official HCT scheme drives the palette.
        else -> schemeFromSeed(seedColor, darkTheme, contrastLevel)
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ReaderShapes,
        typography = ReaderTypography,
        content = content,
    )
}

/**
 * Page background: the low container tone in both themes. Keeping the page on the same
 * container level in dark mode means a seed change visibly shifts the background, while the
 * cards and bars stay one level above it.
 */
@Composable
fun readerPageColor(): Color = MaterialTheme.colorScheme.surfaceContainerLow
