package dev.tyler.cyclopedia.ui.render

import dev.tyler.cyclopedia.model.Block

/**
 * How blocks map onto the article's lazy list — pure JVM, so the jump-to
 * arithmetic the table of contents relies on is tested without a device.
 *
 * A list becomes one lazy item per top-level item (an outline article's
 * multi-hundred-item lists compose as they scroll into view); every other
 * block is one item. Tables stay whole: their rows share one horizontal
 * scroll.
 */
object RenderPlan {

    sealed interface Item {
        val key: String
        val blockIndex: Int

        data class Whole(override val blockIndex: Int, val block: Block) : Item {
            override val key get() = "b$blockIndex"
        }

        data class ListRow(override val blockIndex: Int, val list: Block.ListBlock, val item: Int) : Item {
            override val key get() = "b$blockIndex-i$item"
        }
    }

    fun items(blocks: List<Block>): List<Item> = buildList {
        blocks.forEachIndexed { i, block ->
            when (block) {
                is Block.ListBlock -> block.items.indices.forEach { r -> add(Item.ListRow(i, block, r)) }
                else -> add(Item.Whole(i, block))
            }
        }
    }

    /** The lazy-list index where block [blockIndex] starts. */
    fun lazyIndexOf(items: List<Item>, blockIndex: Int): Int =
        items.indexOfFirst { it.blockIndex == blockIndex }.coerceAtLeast(0)

    /** The table of contents: every heading, with the block index it jumps to. */
    fun headings(blocks: List<Block>): List<Pair<Int, Block.Heading>> =
        blocks.withIndex().mapNotNull { (i, b) -> (b as? Block.Heading)?.let { i to it } }
}
