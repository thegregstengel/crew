package app.crewrower.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CrewNavy = Color(0xFF081420)
val CrewNavyElevated = Color(0xFF0F2234)
val CrewGlassBg = Color(0xC80A1926)
val CrewGlassBorder = Color(0x4D5EEAD4)
val CrewCyan = Color(0xFF22D3EE)
val CrewCyanBright = Color(0xFF67E8F9)
val CrewAmber = Color(0xFFF59E0B)
val CrewOrange = Color(0xFFF97316)
val CrewRed = Color(0xFFEF4444)
val CrewGreen = Color(0xFF10B981)
val CrewTextPrimary = Color(0xFFF8FAFC)
val CrewTextSecondary = Color(0xFF94A3B8)

private val CrewDarkColors = darkColorScheme(
    primary = CrewCyan,
    onPrimary = Color(0xFF04222B),
    secondary = CrewAmber,
    onSecondary = Color(0xFF291700),
    background = CrewNavy,
    onBackground = CrewTextPrimary,
    surface = CrewNavyElevated,
    onSurface = CrewTextPrimary,
    surfaceVariant = Color(0xFF152C42),
    onSurfaceVariant = CrewTextSecondary,
    outline = CrewGlassBorder,
)

@Composable
fun CrewTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CrewDarkColors,
        content = content,
    )
}

fun parseComposeColor(hex: String, fallback: Color = CrewCyan): Color {
    val clean = hex.trim().removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return fallback
    return when (clean.length) {
        6 -> Color(0xFF000000L or value)
        8 -> Color(value)
        else -> fallback
    }
}

fun formatSplit(secPer500: Float?): String {
    if (secPer500 == null || secPer500 <= 0f || secPer500 > 600f) return "--:--"
    val total = secPer500.toInt()
    val min = total / 60
    val sec = total % 60
    return "%d:%02d".format(min, sec)
}

fun formatClock(elapsedSec: Int): String {
    val s = elapsedSec.coerceAtLeast(0)
    val mins = s / 60
    val secs = s % 60
    return "%02d:%02d".format(mins, secs)
}
