package dev.tyler.cyclopedia.math

/**
 * Polylines for the parts of math that must stretch: brackets, braces, bars,
 * root signs, arrows, wide accents. Drawn as lines, so they reach any size
 * with no font support. All coordinates are px, y down; each shape fills the
 * box (x, top, w, h) it is given.
 */
internal object Shapes {

    private const val SEGMENTS = 10

    private class Path {
        val pts = ArrayList<Float>()
        fun to(x: Float, y: Float) { pts.add(x); pts.add(y) }
        fun quad(x0: Float, y0: Float, cx: Float, cy: Float, x1: Float, y1: Float) {
            for (i in 0..SEGMENTS) {
                val t = i / SEGMENTS.toFloat(); val u = 1 - t
                to(u * u * x0 + 2 * u * t * cx + t * t * x1, u * u * y0 + 2 * u * t * cy + t * t * y1)
            }
        }
        fun build() = pts.toFloatArray()
    }

    private fun mirror(points: FloatArray, x: Float, w: Float): FloatArray =
        FloatArray(points.size) { i -> if (i % 2 == 0) x + w - (points[i] - x) else points[i] }

    /** A stretched delimiter of kind [ch] filling (x, top, w, h); null when [ch] is not a drawable delimiter. */
    fun delimiter(ch: String, x: Float, top: Float, w: Float, h: Float): List<FloatArray>? {
        val bottom = top + h
        val mid = top + h / 2
        return when (ch) {
            // A quadratic curve only gets halfway to its control point, so the control
            // sits outside the box for the bow to reach the left edge.
            "(" -> listOf(Path().apply { quad(x + w * 0.9f, top, x - w * 0.7f, mid, x + w * 0.9f, bottom) }.build())
            ")" -> delimiter("(", x, top, w, h)?.map { mirror(it, x, w) }
            "[" -> listOf(Path().apply {
                to(x + w * 0.85f, top); to(x + w * 0.3f, top); to(x + w * 0.3f, bottom); to(x + w * 0.85f, bottom)
            }.build())
            "]" -> delimiter("[", x, top, w, h)?.map { mirror(it, x, w) }
            "{" -> listOf(Path().apply {
                val arm = minOf(h * 0.12f, w * 0.9f)
                val spine = x + w * 0.5f
                quad(x + w * 0.95f, top, spine, top, spine, top + arm)
                to(spine, mid - arm)
                quad(spine, mid - arm * 0.2f, x + w * 0.05f, mid, x + w * 0.05f, mid)
                quad(x + w * 0.05f, mid, spine, mid + arm * 0.2f, spine, mid + arm)
                to(spine, bottom - arm)
                quad(spine, bottom - arm, spine, bottom, x + w * 0.95f, bottom)
            }.build())
            "}" -> delimiter("{", x, top, w, h)?.map { mirror(it, x, w) }
            "|", "∣" -> listOf(floatArrayOf(x + w / 2, top, x + w / 2, bottom))
            "‖", "∥" -> listOf(floatArrayOf(x + w * 0.3f, top, x + w * 0.3f, bottom), floatArrayOf(x + w * 0.7f, top, x + w * 0.7f, bottom))
            "⟨", "〈" -> listOf(floatArrayOf(x + w * 0.85f, top, x + w * 0.15f, mid, x + w * 0.85f, bottom))
            "⟩", "〉" -> listOf(floatArrayOf(x + w * 0.15f, top, x + w * 0.85f, mid, x + w * 0.15f, bottom))
            "⌊" -> listOf(floatArrayOf(x + w * 0.3f, top, x + w * 0.3f, bottom, x + w * 0.85f, bottom))
            "⌋" -> listOf(floatArrayOf(x + w * 0.7f, top, x + w * 0.7f, bottom, x + w * 0.15f, bottom))
            "⌈" -> listOf(floatArrayOf(x + w * 0.85f, top, x + w * 0.3f, top, x + w * 0.3f, bottom))
            "⌉" -> listOf(floatArrayOf(x + w * 0.15f, top, x + w * 0.7f, top, x + w * 0.7f, bottom))
            "/" -> listOf(floatArrayOf(x + w * 0.9f, top, x + w * 0.1f, bottom))
            "\\", "∖" -> listOf(floatArrayOf(x + w * 0.1f, top, x + w * 0.9f, bottom))
            else -> null
        }
    }

    /** The width a stretched delimiter wants at height [h] for a font size [em]. */
    fun delimiterWidth(ch: String, h: Float, em: Float): Float = when (ch) {
        "|", "∣" -> 0.25f * em
        "‖", "∥" -> 0.4f * em
        "{", "}" -> (0.4f * em + 0.02f * h).coerceAtMost(0.7f * em)
        "(", ")" -> (0.35f * em + 0.04f * h).coerceAtMost(0.7f * em)
        else -> (0.35f * em + 0.02f * h).coerceAtMost(0.6f * em)
    }

    /** A root sign from (x, top) to (x + w, bottom); the content's overbar is a separate rule. */
    fun radical(x: Float, top: Float, w: Float, bottom: Float): FloatArray {
        val h = bottom - top
        return floatArrayOf(
            x, top + h * 0.62f,
            x + w * 0.22f, top + h * 0.52f,
            x + w * 0.5f, bottom,
            x + w, top,
        )
    }

    /** Horizontal stretchy marks spanning (x, top, w, h); null when [ch] is not one. */
    fun horizontal(ch: String, x: Float, top: Float, w: Float, h: Float): List<FloatArray>? {
        val bottom = top + h
        val mid = top + h / 2
        val head = minOf(h * 0.9f, w * 0.3f)
        return when (ch) {
            "⏞" -> listOf(Path().apply {
                val c = x + w / 2
                quad(x, bottom, x, mid, x + head, mid); to(c - head, mid)
                quad(c - head * 0.3f, mid, c, top, c, top); quad(c, top, c + head * 0.3f, mid, c + head, mid)
                to(x + w - head, mid); quad(x + w - head, mid, x + w, mid, x + w, bottom)
            }.build())
            "⏟" -> horizontal("⏞", x, top, w, h)?.map { flipY(it, top, h) }
            "⎴" -> listOf(floatArrayOf(x, bottom, x, top, x + w, top, x + w, bottom))
            "⎵" -> listOf(floatArrayOf(x, top, x, bottom, x + w, bottom, x + w, top))
            "⏜" -> listOf(Path().apply { quad(x, bottom, x + w / 2, top - h, x + w, bottom) }.build())
            "⏝" -> listOf(Path().apply { quad(x, top, x + w / 2, bottom + h, x + w, top) }.build())
            "^", "ˆ", "̂" -> listOf(floatArrayOf(x, bottom, x + w / 2, top, x + w, bottom))
            "ˇ", "̌" -> listOf(floatArrayOf(x, top, x + w / 2, bottom, x + w, top))
            "~", "˜", "̃" -> listOf(Path().apply {
                quad(x, bottom, x + w * 0.25f, top - h * 0.3f, x + w * 0.5f, mid)
                quad(x + w * 0.5f, mid, x + w * 0.75f, bottom + h * 0.3f, x + w, top)
            }.build())
            "→", "⟶", "⃗", "⃗" -> arrow(x, mid, w, head, right = true)
            "←", "⟵" -> arrow(x, mid, w, head, left = true)
            "↔", "⟷" -> arrow(x, mid, w, head, left = true, right = true)
            "⇒", "⟹" -> doubleArrow(x, mid, w, head, h)
            "⇌" -> listOf(
                floatArrayOf(x, mid - h * 0.2f, x + w, mid - h * 0.2f, x + w - head, mid - h * 0.2f - head * 0.6f),
                floatArrayOf(x + w, mid + h * 0.2f, x, mid + h * 0.2f, x + head, mid + h * 0.2f + head * 0.6f),
            )
            "↦" -> arrow(x, mid, w, head, right = true) + listOf(floatArrayOf(x, mid - head * 0.6f, x, mid + head * 0.6f))
            else -> null
        }
    }

    fun isHorizontal(ch: String): Boolean = ch in HORIZONTAL

    private val HORIZONTAL = setOf(
        "⏞", "⏟", "⎴", "⎵", "⏜", "⏝", "^", "ˆ", "\u0302", "ˇ", "\u030C", "~", "˜", "\u0303",
        "→", "⟶", "⃗", "\u20D7", "←", "⟵", "↔", "⟷", "⇒", "⟹", "⇌", "↦",
    )

    private fun flipY(points: FloatArray, top: Float, h: Float): FloatArray =
        FloatArray(points.size) { i -> if (i % 2 == 1) top + h - (points[i] - top) else points[i] }

    private fun arrow(x: Float, y: Float, w: Float, head: Float, left: Boolean = false, right: Boolean = false): List<FloatArray> {
        val out = mutableListOf(floatArrayOf(x, y, x + w, y))
        if (right) out.add(floatArrayOf(x + w - head, y - head * 0.6f, x + w, y, x + w - head, y + head * 0.6f))
        if (left) out.add(floatArrayOf(x + head, y - head * 0.6f, x, y, x + head, y + head * 0.6f))
        return out
    }

    private fun doubleArrow(x: Float, y: Float, w: Float, head: Float, h: Float): List<FloatArray> {
        val gap = h * 0.15f
        return listOf(
            floatArrayOf(x, y - gap, x + w - head * 0.4f, y - gap),
            floatArrayOf(x, y + gap, x + w - head * 0.4f, y + gap),
            floatArrayOf(x + w - head, y - head * 0.7f, x + w, y, x + w - head, y + head * 0.7f),
        )
    }
}
