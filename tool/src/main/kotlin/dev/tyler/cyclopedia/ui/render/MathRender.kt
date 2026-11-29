package dev.tyler.cyclopedia.ui.render

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.thelightphone.sdk.ui.LightThemeTokens
import dev.tyler.cyclopedia.math.MathBox
import dev.tyler.cyclopedia.math.MathMetrics
import dev.tyler.cyclopedia.math.MathOp
import dev.tyler.cyclopedia.math.TextBox

/**
 * Glyph metrics from the phone's serif face (Noto Serif), the face math is
 * set in; per-glyph font fallback covers the math alphabets and arrows.
 * Measured on the main thread during composition; synchronized all the same.
 */
internal object PaintMetrics : MathMetrics {
    private val faces = arrayOf(
        Typeface.SERIF,
        Typeface.create(Typeface.SERIF, Typeface.BOLD),
        Typeface.create(Typeface.SERIF, Typeface.ITALIC),
        Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC),
    )
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = Rect()

    fun face(italic: Boolean, bold: Boolean): Typeface = faces[(if (bold) 1 else 0) + (if (italic) 2 else 0)]

    @Synchronized
    override fun measure(text: String, sizePx: Float, italic: Boolean, bold: Boolean): TextBox {
        paint.typeface = face(italic, bold)
        paint.textSize = sizePx
        val width = paint.measureText(text)
        paint.getTextBounds(text, 0, text.length, bounds)
        if (bounds.isEmpty) return TextBox(width, 0f, 0f, 0f, width)
        return TextBox(width, -bounds.top.toFloat(), bounds.bottom.toFloat(), bounds.left.toFloat(), bounds.right.toFloat())
    }

    /** Every character of [text] has a glyph in some installed font. */
    @Synchronized
    override fun canDraw(text: String): Boolean {
        paint.typeface = faces[0]
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            if (!Character.isWhitespace(cp) && !paint.hasGlyph(text.substring(i, i + n))) return false
            i += n
        }
        return true
    }
}

/**
 * Draws a laid-out formula: its baseline [baseline] px from the top, scaled
 * by [scale]. Ink and muted ink come from the theme, like all text.
 */
@Composable
internal fun MathCanvas(box: MathBox, scale: Float, baseline: Float, modifier: Modifier = Modifier) {
    val ink = LightThemeTokens.colors.content.toArgb()
    val muted = LightThemeTokens.colors.contentSecondary.toArgb()
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val path = remember { Path() }
    Canvas(modifier) {
        drawIntoCanvas { canvas ->
            val c = canvas.nativeCanvas
            c.save()
            c.translate(0f, baseline)
            c.scale(scale, scale)
            for (op in box.ops) {
                when (op) {
                    is MathOp.Glyph -> {
                        paint.style = Paint.Style.FILL
                        paint.typeface = PaintMetrics.face(op.italic, op.bold)
                        paint.textSize = op.size
                        paint.color = if (op.muted) muted else ink
                        c.drawText(op.text, op.x, op.baseline, paint)
                    }
                    is MathOp.Rule -> {
                        paint.style = Paint.Style.FILL
                        paint.color = if (op.muted) muted else ink
                        c.drawRect(op.x, op.top, op.x + op.width, op.top + op.height, paint)
                    }
                    is MathOp.Stroke -> {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = op.width
                        paint.strokeCap = Paint.Cap.ROUND
                        paint.strokeJoin = Paint.Join.ROUND
                        paint.color = if (op.muted) muted else ink
                        path.rewind()
                        path.moveTo(op.points[0], op.points[1])
                        var i = 2
                        while (i + 1 < op.points.size) {
                            path.lineTo(op.points[i], op.points[i + 1])
                            i += 2
                        }
                        c.drawPath(path, paint)
                    }
                }
            }
            c.restore()
        }
    }
}
