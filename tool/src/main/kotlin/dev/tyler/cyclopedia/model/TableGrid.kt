package dev.tyler.cyclopedia.model

/**
 * Pure-JVM table helpers: span expansion and color → gray shading.
 */
object TableGrid {

    /** Hard caps: a table wider or longer than this is malformed or a layout trick. */
    const val MAX_COLUMNS = 64
    const val MAX_SPAN = 64

    /**
     * One position of the expanded grid: the cell that covers it and the
     * position of that cell's top-left corner. A position is the cell's
     * "origin" when ([row], [column]) equals ([originRow], [originColumn]).
     */
    data class Slot(val cell: TableCell, val originRow: Int, val originColumn: Int)

    /**
     * Lays [rows] out the way HTML does: each cell takes the next free
     * position in its row and covers rowSpan × colSpan positions. Returns a
     * rectangular grid; positions no cell covers are null.
     */
    fun expand(rows: List<List<TableCell>>): List<List<Slot?>> {
        val grid = ArrayList<ArrayList<Slot?>>()
        fun ensure(r: Int, c: Int) {
            while (grid.size <= r) grid.add(ArrayList())
            val row = grid[r]
            while (row.size <= c) row.add(null)
        }
        rows.forEachIndexed { r, cells ->
            ensure(r, 0)
            var c = 0
            for (cell in cells) {
                while (c < MAX_COLUMNS && grid[r].getOrNull(c) != null) c++
                if (c >= MAX_COLUMNS) break
                val rowSpan = cell.rowSpan.coerceIn(1, minOf(MAX_SPAN, rows.size - r))
                val colSpan = cell.colSpan.coerceIn(1, minOf(MAX_SPAN, MAX_COLUMNS - c))
                for (dr in 0 until rowSpan) for (dc in 0 until colSpan) {
                    ensure(r + dr, c + dc)
                    if (grid[r + dr][c + dc] == null) grid[r + dr][c + dc] = Slot(cell, r, c)
                }
                c += colSpan
            }
        }
        val width = grid.maxOfOrNull { it.size } ?: 0
        return grid.map { row -> List(width) { row.getOrNull(it) } }
    }

    /**
     * Shared column widths: single-column cells set each column's width
     * (clamped to [minPx]..[maxPx]); a spanning cell wider than its columns
     * widens the last column it covers. Only the first [measureRowCap] rows
     * are measured. A column with nothing visible in it collapses to zero.
     */
    fun columnWidths(
        grid: List<List<Slot?>>,
        minPx: Float,
        maxPx: Float,
        measureRowCap: Int = 80,
        measure: (TableCell) -> Float,
    ): List<Float> {
        val columns = grid.firstOrNull()?.size ?: 0
        if (columns == 0) return emptyList()
        val widths = FloatArray(columns) { minPx }
        val rows = grid.take(measureRowCap)
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, slot ->
                if (slot != null && slot.originRow == r && slot.originColumn == c && slot.cell.colSpan <= 1) {
                    widths[c] = maxOf(widths[c], measure(slot.cell).coerceIn(minPx, maxPx))
                }
            }
        }
        rows.forEachIndexed { r, row ->
            row.forEachIndexed { c, slot ->
                if (slot != null && slot.originRow == r && slot.originColumn == c && slot.cell.colSpan > 1) {
                    val last = minOf(columns - 1, c + slot.cell.colSpan - 1)
                    val covered = (c..last).sumOf { widths[it].toDouble() }.toFloat()
                    val needed = measure(slot.cell).coerceAtMost(maxPx * (last - c + 1))
                    if (needed > covered) widths[last] += needed - covered
                }
            }
        }
        // A column nothing visible lives in (typically the portrait column of
        // a list, since pictures are not drawn in cells) takes no width.
        for (c in 0 until columns) {
            val empty = grid.all { row ->
                val slot = row.getOrNull(c)
                slot == null || (slot.cell.text.isBlank() && slot.cell.shade == null)
            }
            if (empty) widths[c] = 0f
        }
        return widths.toList()
    }

    // --- Cell color → gray -------------------------------------------------

    /**
     * Darkness (0 white … 1 black) of the background color named in a cell's
     * `style` (background / background-color) or `bgcolor`, or null when
     * there is none, it cannot be read, or it is a neutral near-white (the
     * table chrome, not data). Pastels are kept: a light green "won" cell
     * still differs from an uncolored one.
     */
    fun shade(style: String?, bgcolor: String?): Float? {
        val raw = backgroundColor(style) ?: bgcolor?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val rgb = parseColor(raw) ?: return null
        val (r, g, b) = rgb
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val luminance = 0.2126f * lin(r) + 0.7152f * lin(g) + 0.0722f * lin(b)
        val neutral = max - min < 0.06f
        if (neutral && luminance > 0.78f) return null
        return (1f - luminance).coerceIn(0f, 1f)
    }

    private fun lin(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

    private val BACKGROUND = Regex("""background(?:-color)?\s*:\s*([^;!]+)""", RegexOption.IGNORE_CASE)

    private fun backgroundColor(style: String?): String? =
        style?.let { BACKGROUND.find(it)?.groupValues?.get(1)?.trim() }

    private val NAMED = mapOf(
        "white" to "#ffffff", "black" to "#000000", "red" to "#ff0000", "green" to "#008000",
        "blue" to "#0000ff", "yellow" to "#ffff00", "orange" to "#ffa500", "pink" to "#ffc0cb",
        "purple" to "#800080", "gray" to "#808080", "grey" to "#808080", "silver" to "#c0c0c0",
        "lightgreen" to "#90ee90", "lightblue" to "#add8e6", "lightgray" to "#d3d3d3",
        "lightgrey" to "#d3d3d3", "gold" to "#ffd700", "lime" to "#00ff00", "aqua" to "#00ffff",
        "cyan" to "#00ffff", "navy" to "#000080", "maroon" to "#800000", "teal" to "#008080",
        "olive" to "#808000", "salmon" to "#fa8072", "khaki" to "#f0e68c", "lavender" to "#e6e6fa",
    )

    /** "#rgb", "#rrggbb", "rgb(r, g, b)" or a common color name → channels in 0..1. */
    internal fun parseColor(value: String): Triple<Float, Float, Float>? {
        var v = value.trim().lowercase()
        v = NAMED[v] ?: v
        if (v.startsWith("#")) {
            val hex = v.substring(1).takeWhile { it.isLetterOrDigit() }
            val full = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                6 -> hex
                else -> return null
            }
            val n = full.toIntOrNull(16) ?: return null
            return Triple(((n shr 16) and 0xFF) / 255f, ((n shr 8) and 0xFF) / 255f, (n and 0xFF) / 255f)
        }
        if (v.startsWith("rgb")) {
            val parts = v.substringAfter('(').substringBefore(')').split(',', ' ', '/')
                .filter { it.isNotBlank() }.take(3).map { it.trim().removeSuffix("%").toFloatOrNull() ?: return null }
            if (parts.size < 3) return null
            return Triple(parts[0] / 255f, parts[1] / 255f, parts[2] / 255f)
        }
        return null
    }
}
