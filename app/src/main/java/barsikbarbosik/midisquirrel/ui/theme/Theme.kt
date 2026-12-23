package barsikbarbosik.midisquirrel.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = MidiGreen,
    secondary = TealGrey80,
    tertiary = Pink80
)

private val LightColorScheme = lightColorScheme(
    primary = MidiGreen,
    secondary = TealGrey40,
    tertiary = Pink40,
    // teal-tinted containers instead of Material's default lilac (status card, hint banner)
    secondaryContainer = Color(0xFFD5EFEA),
    onSecondaryContainer = Color(0xFF0B3F39),
    surfaceVariant = Color(0xFFE2ECEA),
    onSurfaceVariant = Color(0xFF3F4947),
    // a grey page (near-white reads as white on TVs), light cards and dialogs on it
    background = Color(0xFFD8DDE1),
    surface = Color(0xFFD8DDE1),
    surfaceContainerLow = Color(0xFFF3F5F7),
    surfaceContainer = Color(0xFFF3F5F7),
    surfaceContainerHigh = Color(0xFFF3F5F7),
    surfaceContainerHighest = Color(0xFFE6EAED)

    /* Other default colors to override
    background = Color(0xFFFFFBFE),
    surface = Color(0xFFFFFBFE),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    */
)

/**
 * Control colours, in 16 columns. [body]: the swatches offered in a control's settings (the control's colour);
 * [accent]: a darker partner in the same column, used for thin lines and markers where the body colour is too
 * light to read on the pale panel (see ControlStyle.line). Black can't get darker: its accent is dark grey.
 */
object KnobColors {
    val body = listOf(
        Color(0xFF9C0418), // wine
        Color(0xFFD21519), // red
        Color(0xFFFF3E16), // vermilion
        Color(0xFFFF7C0A), // orange
        Color(0xFFFFCA00), // yellow
        Color(0xFF00C850), // green
        Color(0xFF00CC9B), // teal
        Color(0xFF00AEC3), // petrol
        Color(0xFF008CDF), // sky blue
        Color(0xFF0066EC), // blue
        Color(0xFF6839F2), // indigo
        Color(0xFFA211F4), // purple
        Color(0xFFFF44B9), // pink
        Color(0xFFA0522D), // brown
        Color(0xFF9E9E9E), // grey
        Color(0xFF000000)  // black
    )
    val accent = listOf(
        Color(0xFF771630),
        Color(0xFFA92930),
        Color(0xFFE14D31),
        Color(0xFFC85A00),
        Color(0xFFC99A00),
        Color(0xFF008A38),
        Color(0xFF00A389),
        Color(0xFF008D96),
        Color(0xFF00749F),
        Color(0xFF0059A4),
        Color(0xFF4F39A5),
        Color(0xFF751CA7),
        Color(0xFFC2307A),
        Color(0xFF8B4200),
        Color(0xFF7B7A7A),
        Color(0xFF404040)
    )

    /** Grey: the colour of a new control. */
    val default = Color(0xFF9E9E9E)

    /** The partner of a body colour (knob arc etc.); a colour not in the palette is its own accent. */
    fun accentFor(color: Color): Color = body.indexOf(color).let { i -> if (i >= 0) accent[i] else color }
}



@Composable
fun MidiSquirrelTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography
    ) {
        // Material pads small controls with an invisible 48 dp touch area. The remote focus ring is drawn on a
        // control's bounds, so that padding made it taller than the visible button, with rounder ends.
        // Without it the bounds are the visible shape (buttons stay 40 dp tall, full width).
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp, content = content)
    }
}
