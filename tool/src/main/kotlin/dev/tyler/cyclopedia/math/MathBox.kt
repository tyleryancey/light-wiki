package dev.tyler.cyclopedia.math

/**
 * Metrics of a run of text, in px: advance width, ink height above the
 * baseline and depth below it, and the ink's left and right edges.
 */
data class TextBox(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val inkLeft: Float = 0f,
    val inkRight: Float = width,
)

/**
 * The one thing layout needs from the platform: how big a string is in the
 * math font. Android supplies a Paint-backed implementation; tests a fake.
 */
interface MathMetrics {
    fun measure(text: String, sizePx: Float, italic: Boolean, bold: Boolean): TextBox

    /** False when no installed font can draw [text]; layout then falls back to plain letters. */
    fun canDraw(text: String): Boolean = true
}

/** A drawing instruction, in px, with y growing downward and y = 0 on the formula's baseline. */
sealed interface MathOp {
    data class Glyph(
        val text: String,
        val x: Float,
        val baseline: Float,
        val size: Float,
        val italic: Boolean,
        val bold: Boolean,
        val muted: Boolean,
    ) : MathOp

    /** A filled rectangle: fraction bars, overlines, root tops. */
    data class Rule(val x: Float, val top: Float, val width: Float, val height: Float, val muted: Boolean) : MathOp

    /** A polyline (x0, y0, x1, y1, …) stroked at [width]: stretched brackets, braces, root signs, arrows. */
    class Stroke(val points: FloatArray, val width: Float, val muted: Boolean) : MathOp {
        val minY: Float get() = (1 until points.size step 2).minOf { points[it] }
        val maxY: Float get() = (1 until points.size step 2).maxOf { points[it] }
        val minX: Float get() = (0 until points.size step 2).minOf { points[it] }
        val maxX: Float get() = (0 until points.size step 2).maxOf { points[it] }
    }
}

/**
 * A laid-out piece of math: its size around the baseline and what to draw.
 * Ops are relative to the box's own origin (left edge, baseline).
 */
class MathBox(val width: Float, val ascent: Float, val descent: Float, val ops: List<MathOp>) {
    val height: Float get() = ascent + descent

    /** This box's ops translated by ([dx], [dy]). */
    fun moved(dx: Float, dy: Float): List<MathOp> {
        if (dx == 0f && dy == 0f) return ops
        return ops.map { op ->
            when (op) {
                is MathOp.Glyph -> op.copy(x = op.x + dx, baseline = op.baseline + dy)
                is MathOp.Rule -> op.copy(x = op.x + dx, top = op.top + dy)
                is MathOp.Stroke -> MathOp.Stroke(
                    FloatArray(op.points.size) { i -> op.points[i] + if (i % 2 == 0) dx else dy },
                    op.width,
                    op.muted,
                )
            }
        }
    }

    companion object {
        val EMPTY = MathBox(0f, 0f, 0f, emptyList())
    }
}
