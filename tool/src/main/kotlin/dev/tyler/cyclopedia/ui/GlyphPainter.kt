package dev.tyler.cyclopedia.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer

/**
 * A short glyph ("a", "A") drawn as a painter, so it can sit in a
 * `LightBarButton.Icon` — the bar's text buttons drop their content
 * description, icon buttons keep it, and a screen reader should hear
 * "Smaller text", not "a".
 */
private class GlyphPainter(private val layout: TextLayoutResult) : Painter() {
    override val intrinsicSize: Size get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        val w = layout.size.width.toFloat()
        val h = layout.size.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val fit = minOf(1f, size.width / w, size.height / h)
        scale(fit, pivot = center) {
            drawText(layout, topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f))
        }
    }
}

@Composable
fun rememberGlyphPainter(text: String, style: TextStyle): Painter {
    val measurer = rememberTextMeasurer()
    return remember(text, style, measurer) { GlyphPainter(measurer.measure(text, style)) }
}
