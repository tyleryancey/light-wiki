package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.lang.Markup
import dev.tyler.cyclopedia.lang.WikiLanguage
import dev.tyler.cyclopedia.parser.HtmlNode
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlNode.TextNode
import dev.tyler.cyclopedia.parser.HtmlNodes

/**
 * A single linked entry on a disambiguation page (e.g. "Mercury (element)").
 * [title] re-enters the normal article flow; [description] is the plain-text
 * gloss following the link, when present.
 */
data class DisambiguationEntry(
    val title: String,
    val description: String?,
)

/**
 * Entries grouped under section headings ("Companies", "Music"). Leading
 * pre-heading entries form a section with [heading] = null.
 */
data class DisambiguationSection(
    val heading: String?,
    val entries: List<DisambiguationEntry>,
)

/**
 * Extracts linked entries from a disambiguation page. Runs against the RAW
 * parsed tree — disambig pages skip [ArticlePipeline] entirely, because the
 * link targets it needs are exactly what the pipeline unwraps. The chooser
 * this feeds is the only navigation surface in the app.
 * Exclusion rules: `rendering-exclusions.md` §8.
 */
object DisambigParser {

    private val NON_ENTRY_CLASSES = Markup.NAVBOX_CLASSES + Markup.LOCAL_NAVBOXES.values.flatten() + setOf(
        "sistersitebox", "side-box", "vertical-navbox",
        "toc", "tocright", "metadata", "noprint", "thumb", "mw-editsection",
    )

    fun parse(root: Element, language: WikiLanguage = WikiLanguage.EN): List<DisambiguationSection> {
        val container = HtmlNodes.contentRoot(root)

        val sections = ArrayList<DisambiguationSection>()
        var currentHeading: String? = null
        var currentEntries = ArrayList<DisambiguationEntry>()

        fun flush() {
            if (currentEntries.isNotEmpty()) {
                sections.add(DisambiguationSection(currentHeading, currentEntries.toList()))
                currentEntries = ArrayList()
            }
        }

        for (child in container.children) {
            if (child !is Element || isNonEntryChrome(child)) continue
            when {
                isHeading2(child) -> {
                    flush()
                    currentHeading = headingText(child)
                }
                child.name == "ul" || child.name == "ol" -> {
                    for (li in child.children) {
                        if (li is Element && li.name == "li" && !isNonEntryChrome(li)) {
                            extractEntry(li, language)?.let(currentEntries::add)
                        }
                    }
                }
            }
        }
        flush()
        return sections
    }

    private fun isNonEntryChrome(el: Element): Boolean =
        el.classes.any { it in NON_ENTRY_CLASSES }

    private fun isHeading2(el: Element): Boolean =
        HtmlNodes.headingOf(el)?.name == "h2"

    private fun headingText(el: Element): String? {
        val h2 = HtmlNodes.headingOf(el)?.takeIf { it.name == "h2" } ?: return null
        return flatText(h2).trim().takeIf { it.isNotEmpty() }
    }

    /**
     * An `<li>` becomes an entry iff its first usable `<a>` is an article
     * link. "Usable" excludes external interwiki (`extiw`), red links
     * (`new`), and MediaWiki non-article namespaces. Chrome inside the li
     * (e.g. a nested sister-site box) never contributes links.
     */
    private fun extractEntry(li: Element, language: WikiLanguage): DisambiguationEntry? {
        val link = HtmlNodes.findFirst(li, skip = ::isNonEntryChrome) { it.name == "a" && WikiLinks.isArticleLink(it, language) }
            ?: return null

        val linkText = flatText(link).trim()
        val title = (link.attrs["title"]?.takeIf { it.isNotBlank() } ?: linkText).trim()
        if (title.isEmpty()) return null

        val description = flatText(li).trim()
            .removePrefix(linkText)
            .trimStart(',', ' ', ':', '–', '-', ' ')
            .trim()
            .takeIf { it.isNotEmpty() }

        return DisambiguationEntry(title = title, description = description)
    }

    /**
     * Text content with chrome elements skipped throughout — the donor
     * removed `NON_ENTRY_SELECTORS` globally before extracting any text, so
     * chrome nested inside headings or entries must not leak (M3 review
     * finding 2).
     */
    private fun flatText(root: Element): String {
        val sb = StringBuilder()
        val stack = ArrayDeque<HtmlNode>()
        for (i in root.children.indices.reversed()) stack.addLast(root.children[i])
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is TextNode -> sb.append(n.text)
                is Element -> {
                    if (isNonEntryChrome(n)) continue
                    for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
                }
            }
        }
        return sb.toString()
    }
}
