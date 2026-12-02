package dev.tyler.cyclopedia.ui.render

import dev.tyler.cyclopedia.model.Block
import dev.tyler.cyclopedia.model.InlineSpan
import dev.tyler.cyclopedia.model.ListItem
import kotlin.test.Test
import kotlin.test.assertEquals

class RenderPlanTest {

    private val list = Block.ListBlock(false, List(3) { ListItem(listOf(InlineSpan("item $it"))) })

    private val blocks = listOf(
        Block.Paragraph(listOf(InlineSpan("lead"))),
        list,
        Block.Heading(2, "History"),
        Block.Paragraph(listOf(InlineSpan("body"))),
        Block.Heading(3, "Early"),
    )

    @Test
    fun `a list expands to one lazy item per top-level item`() {
        assertEquals(7, RenderPlan.items(blocks).size)
    }

    @Test
    fun `the contents jump lands on the heading, not on the block index`() {
        val items = RenderPlan.items(blocks)
        val (historyBlock, _) = RenderPlan.headings(blocks).first()
        assertEquals(2, historyBlock)
        assertEquals(4, RenderPlan.lazyIndexOf(items, historyBlock), "three list rows sit before History")
        assertEquals(6, RenderPlan.lazyIndexOf(items, 4))
    }

    @Test
    fun `the contents lists every heading in order with its level`() {
        assertEquals(listOf(2 to "History", 3 to "Early"), RenderPlan.headings(blocks).map { it.second.level to it.second.text })
    }

    @Test
    fun `keys are unique`() {
        val keys = RenderPlan.items(blocks).map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }
}
