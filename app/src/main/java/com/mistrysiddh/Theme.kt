package com.mistrysiddh

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Black = Color.Black
private val White = Color.White

// Light theme in black and white only. The window colour is repeated in res/values/themes.xml.
private val Colors = lightColorScheme(
    primary = Black,
    onPrimary = White,
    primaryContainer = Black,
    onPrimaryContainer = White,
    secondary = Black,
    onSecondary = White,
    secondaryContainer = Black,
    onSecondaryContainer = White,
    background = White,
    onBackground = Black,
    surface = White,
    onSurface = Black,
    onSurfaceVariant = Black,
    surfaceContainerLow = White,
    surfaceContainer = White,
    surfaceContainerHigh = White,
    surfaceContainerHighest = White,
    outline = Black,
    outlineVariant = Black,
)

// The same black and white, swapped.
private val DarkColors = darkColorScheme(
    primary = White,
    onPrimary = Black,
    primaryContainer = White,
    onPrimaryContainer = Black,
    secondary = White,
    onSecondary = Black,
    secondaryContainer = White,
    onSecondaryContainer = Black,
    background = Black,
    onBackground = White,
    surface = Black,
    onSurface = White,
    onSurfaceVariant = White,
    surfaceContainerLow = Black,
    surfaceContainer = Black,
    surfaceContainerHigh = Black,
    surfaceContainerHighest = Black,
    outline = White,
    outlineVariant = White,
)

/** Settings kept on the phone. */
object Prefs {
    var dark by mutableStateOf(false)
        private set

    /** The announcement this phone's user closed, by its publish time. A new announcement has a new time, so it shows again. */
    var dismissedAnnouncement by mutableStateOf(0L)
        private set

    /** The weekly update check. On by default. */
    var weekly by mutableStateOf(true)
        private set

    /** The last version whose "What's new" the person has seen. */
    var seenVersion by mutableStateOf("")
        private set

    fun setWeekly(context: Context, value: Boolean) {
        weekly = value
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putBoolean("weekly", value).apply()
        Updates.scheduleWeekly(context)
    }

    fun markSeen(context: Context, version: String) {
        seenVersion = version
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putString("seenVersion", version).apply()
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        weekly = prefs.getBoolean("weekly", true)
        seenVersion = prefs.getString("seenVersion", "").orEmpty()
        dark = prefs.getBoolean("dark", false)
        dismissedAnnouncement = prefs.getLong("dismissedAnnouncement", 0L)
    }

    fun dismissAnnouncement(context: Context, id: Long) {
        dismissedAnnouncement = id
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putLong("dismissedAnnouncement", id).apply()
    }

    fun setDark(context: Context, value: Boolean) {
        dark = value
        context.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putBoolean("dark", value).apply()
    }
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val square = RoundedCornerShape(0.dp)
    MaterialTheme(
        colorScheme = if (Prefs.dark) DarkColors else Colors,
        shapes = Shapes(square, square, square, square, square),
        typography = Typography().pixel(),
        content = content,
    )
}

private val PixelFont = FontFamily(Font(R.font.pixelify))

private fun Typography.pixel(): Typography {
    fun TextStyle.px() = copy(fontFamily = PixelFont)
    return Typography(
        displayLarge.px(), displayMedium.px(), displaySmall.px(),
        headlineLarge.px(), headlineMedium.px(), headlineSmall.px(),
        titleLarge.px(), titleMedium.px(), titleSmall.px(),
        bodyLarge.px(), bodyMedium.px(), bodySmall.px(),
        labelLarge.px(), labelMedium.px(), labelSmall.px(),
    )
}
