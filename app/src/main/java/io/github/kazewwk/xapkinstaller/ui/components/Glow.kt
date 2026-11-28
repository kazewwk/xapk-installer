package io.github.kazewwk.xapkinstaller.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerColors
import kotlin.math.max

/**
 * Soft light at the top of the screen. [primary] is the main hue (usually the
 * app icon's colour); [secondary] adds a fainter second source on the right.
 */
@Composable
fun AmbientGlow(primary: Color, modifier: Modifier = Modifier, secondary: Color? = null) {
    val strength = if (InstallerColors.isDark) 0.26f else 0.20f
    Box(
        modifier
            .fillMaxWidth()
            .height(440.dp)
            .drawBehind {
                val radius = max(size.width, size.height) * 0.9f
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = strength), primary.copy(alpha = strength * 0.35f), Color.Transparent),
                        center = Offset(size.width * 0.32f, -size.height * 0.08f),
                        radius = radius,
                    ),
                )
                if (secondary != null) {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(secondary.copy(alpha = strength * 0.7f), Color.Transparent),
                            center = Offset(size.width * 0.95f, size.height * 0.05f),
                            radius = radius * 0.6f,
                        ),
                    )
                }
            },
    )
}

/**
 * A pleasant accent colour taken from an icon: saturated, bright pixels count
 * most, then the result is nudged into a range that reads well as a glow.
 */
@Composable
fun rememberAccent(bitmap: Bitmap?, fallback: Color): Color = remember(bitmap, fallback) {
    bitmap?.let(::accentOf) ?: fallback
}

private fun accentOf(bitmap: Bitmap): Color? = runCatching {
    val side = 24
    val small = Bitmap.createScaledBitmap(bitmap, side, side, true)
    val hsv = FloatArray(3)
    var r = 0.0
    var g = 0.0
    var b = 0.0
    var weight = 0.0
    for (y in 0 until side) for (x in 0 until side) {
        val pixel = small.getPixel(x, y)
        if (android.graphics.Color.alpha(pixel) < 128) continue
        android.graphics.Color.colorToHSV(pixel, hsv)
        val w = hsv[1] * hsv[2] + 0.04
        r += android.graphics.Color.red(pixel) * w
        g += android.graphics.Color.green(pixel) * w
        b += android.graphics.Color.blue(pixel) * w
        weight += w
    }
    if (small !== bitmap) small.recycle()
    if (weight <= 0.0) return@runCatching null
    val average = android.graphics.Color.rgb((r / weight).toInt(), (g / weight).toInt(), (b / weight).toInt())
    android.graphics.Color.colorToHSV(average, hsv)
    if (hsv[1] < 0.12f) return@runCatching null // grey icon: let the theme colour lead
    hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
    hsv[2] = hsv[2].coerceIn(0.70f, 0.95f)
    Color(android.graphics.Color.HSVToColor(hsv))
}.getOrNull()
