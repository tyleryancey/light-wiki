package dev.tyler.cyclopedia.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Span expansion, shared column widths and color → gray, as HTML lays tables out. */
class TableGridTest {

    private fun cell(text: String, colSpan: Int = 1, rowSpan: Int = 1) = TableCell(text, colSpan = colSpan, rowSpan = rowSpan)

    private fun texts(grid: List<List<TableGrid.Slot?>>) = grid.map { row -> row.map { it?.cell?.text } }

    @Test
    fun `a row-spanning cell pushes the next row's cells right`() {
        val grid = TableGrid.expand(
            listOf(
                listOf(cell("a", rowSpan = 2), cell("b")),
                listOf(cell("c")),
            ),
        )
        assertEquals(listOf(listOf("a", "b"), listOf("a", "c")), texts(grid))
        assertEquals(0, grid[1][0]!!.originRow, "the second row's first slot belongs to the cell above")
    }

    @Test
    fun `a column-spanning cell covers its columns and the grid stays rectangular`() {
        val grid = TableGrid.expand(
            listOf(
                listOf(cell("head", colSpan = 3)),
                listOf(cell("x"), cell("y")),
            ),
        )
        assertEquals(listOf(listOf("head", "head", "head"), listOf("x", "y", null)), texts(grid))
    }

    @Test
    fun `spans past the table's end are clipped`() {
        val grid = TableGrid.expand(listOf(listOf(cell("a", rowSpan = 9, colSpan = 999))))
        assertEquals(1, grid.size)
        assertEquals(TableGrid.MAX_COLUMNS, grid[0].size)
    }

    @Test
    fun `columns share the widest single cell and spanning cells widen their last column`() {
        val grid = TableGrid.expand(
            listOf(
                listOf(cell("wide-heading", colSpan = 2)),
                listOf(cell("aa"), cell("b")),
                listOf(cell("aaaa"), cell("b")),
            ),
        )
        val widths = TableGrid.columnWidths(grid, minPx = 1f, maxPx = 100f) { it.text.length.toFloat() }
        assertEquals(4f, widths[0], "column 0 is as wide as its widest single cell")
        assertEquals(12f - 4f, widths[1], "the heading's extra width goes to the last column it covers")
    }

    @Test
    fun `widths are clamped between the minimum and maximum`() {
        val grid = TableGrid.expand(listOf(listOf(cell("x"), cell("y".repeat(500)))))
        assertEquals(listOf(10f, 50f), TableGrid.columnWidths(grid, minPx = 10f, maxPx = 50f) { it.text.length.toFloat() })
    }

    @Test
    fun `background colors become a darkness, chrome whites become nothing`() {
        assertNull(TableGrid.shade(null, null))
        assertNull(TableGrid.shade("background:#ffffff", null))
        assertNull(TableGrid.shade("background-color: #f8f9fa", null), "the wikitable header gray is chrome")
        assertNull(TableGrid.shade("background:transparent", null))
        assertNull(TableGrid.shade("background:url(x.png)", null))
        val red = assertNotNull(TableGrid.shade("background-color:#E81B23", null))
        val blue = assertNotNull(TableGrid.shade("background:#0044C9;color:white", null))
        assertTrue(blue > red, "a darker color is a darker gray")
        assertNotNull(TableGrid.shade(null, "lightgreen"), "bgcolor and color names count")
        assertNotNull(TableGrid.shade("background: rgb(255, 200, 200)", null))
    }

    @Test
    fun `a column with nothing in it takes no width`() {
        val grid = TableGrid.expand(
            listOf(
                listOf(cell("No."), cell(""), cell("Name")),
                listOf(cell("1"), cell(""), cell("Washington")),
            ),
        )
        val widths = TableGrid.columnWidths(grid, minPx = 5f, maxPx = 100f) { it.text.length.toFloat() }
        assertEquals(0f, widths[1], "an image-only column (pictures are not drawn in cells) collapses")
        val shaded = TableGrid.expand(listOf(listOf(TableCell("", shade = 0.5f), cell("x"))))
        assertEquals(5f, TableGrid.columnWidths(shaded, minPx = 5f, maxPx = 100f) { 0f }[0], "a shaded swatch column stays")
    }
}
