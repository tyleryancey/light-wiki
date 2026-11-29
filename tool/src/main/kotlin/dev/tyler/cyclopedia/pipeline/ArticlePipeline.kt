package dev.tyler.cyclopedia.pipeline

import dev.tyler.cyclopedia.parser.HtmlNode
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlNode.TextNode
import dev.tyler.cyclopedia.parser.HtmlNodes

/**
 * Tree→tree transforms over parsed `action=parse&prop=text` output, in the
 * May pipeline order: drop appendix → strip links → fix images → strip
 * clutter → reflow infobox. Passes 2-4 execute fused in one rebuild
 * ([fusedLocalPasses], equivalence-tested against the sequential passes).
 * Contract: `rendering-exclusions.md` (v4).
 *
 * All passes are depth-capped (MAX_DEPTH): content nested absurdly deep is
 * dropped rather than recursed into — real article trees are ~30 levels.
 */
object ArticlePipeline {

    /**
     * Tag of the marker left where something was dropped on purpose (an
     * appendix section, a navigation box, a sidebar, a box of links), with
     * `data-kind` and `data-label` attributes. Extraction turns runs of
     * markers into one note in place, so nothing disappears unannounced.
     */
    const val OMITTED = "lw-omitted"

    /** A hatnote link kept for the reader to follow: `data-title` is the article it opens. */
    const val LINK = "lw-link"

    private const val MAX_DEPTH = 256

    private val APPENDIX_IDS = setOf(
        "See_also",
        "References",
        "External_links",
        "Further_reading",
        // Measured against this repo's own fixture corpus 2026-07-30, contents
        // read rather than inferred: Citations (great-wave 92 li / 43 cite;
        // fourier short-form refs), General_and_cited_sources (27/27),
        // Works_cited (list-presidents 72/72).
        // NOT here, deliberately: Notes and Explanatory_notes hold
        // author-written prose; Sources is a genuine content heading on
        // river and history articles (Nile#Sources is the headwaters
        // section); and Bibliography, in v1's drop set, is the works-list
        // section on biographies (George Orwell's is the subject's own
        // books) — removed in v1.1. The heading id is the only signal and
        // the text is the only way to tell apparatus from content, so an
        // ambiguous id stays out: rendering apparatus is recoverable noise,
        // deleting content is not.
        "Citations",
        "General_and_cited_sources",
        "Works_cited",
        // Composite headings (Tyler, 2026-11-28): sections that pool
        // explanatory notes with the citation list. Mostly apparatus; the
        // ruling accepts losing the occasional explanatory note in them.
        // Measured on enwiki 2026-11-28 by heading search: Notes and
        // references ~21k pages, References and notes ~3.9k, the other four
        // a few hundred each. Plain Notes/Footnotes stay kept (prose).
        "Notes_and_references",
        "References_and_notes",
        "Notes_and_citations",
        "Citations_and_notes",
        "Notes_and_sources",
        "Sources_and_notes",
    )

    /**
     * Classes whose elements are dropped wholesale (exclusions §2). Galleries
     * left this set when they began extracting as figures; hatnotes and
     * message boxes left it when they began showing as unlinked notes and
     * banners. Navigation boxes, sidebars and boxes of links still drop, but
     * leave an [OMITTED] marker behind ([omissionFor]).
     */
    private val CLUTTER_CLASSES = setOf(
        "mw-editsection",
        "navbox",
        "vertical-navbox",
        "metadata",
        "mw-empty-elt",
        "noprint",
        "toc",
        "redirectMsg",
        "sidebar",
        "portalbox",
        "mw-cite-backlink", // the "^" jump-back link at the head of every kept note
        // Coordinates print twice (degrees-minutes-seconds, then decimal); the
        // page's TemplateStyles hide the second copy, and the lexer drops
        // those styles, so the hiding happens here.
        "geo-nondefault",
        "geo-multi-punct",
        "geo-inline-hidden",
    )

    fun process(root: Element): Element =
        reflowInfobox(fusedLocalPasses(dropAppendixSections(root)))

    // --- Pass 1: appendix sections -------------------------------------

    internal fun dropAppendixSections(root: Element): Element =
        rebuild(root, 0) { el, depth, recurse ->
            val kept = ArrayList<HtmlNode>(el.children.size)
            var dropping = false
            for (child in el.children) {
                if (child is Element && isHeading2Container(child)) {
                    dropping = isAppendixHeading(child)
                    if (dropping) {
                        kept.add(marker("section", HtmlNodes.headingOf(child)?.let(::visibleText).orEmpty()))
                        continue
                    }
                }
                if (!dropping) kept.add(child)
            }
            el.copy(children = kept.map { recurse(it, depth + 1) })
        }

    /** Bare `<h2>` or `<div class="mw-heading…">` wrapping one — a top-level section boundary. */
    private fun isHeading2Container(el: Element): Boolean =
        HtmlNodes.headingOf(el)?.name == "h2"

    private fun isAppendixHeading(container: Element): Boolean {
        val h2 = HtmlNodes.headingOf(container)?.takeIf { it.name == "h2" } ?: return false
        if (canonicalHeadingId(h2.attrs["id"]) in APPENDIX_IDS) return true
        // Legacy shape: id on a nested <span class="mw-headline">.
        return HtmlNodes.findFirst(h2) {
            it.name == "span" && "mw-headline" in it.classes && canonicalHeadingId(it.attrs["id"]) in APPENDIX_IDS
        } != null
    }

    /**
     * MediaWiki de-duplicates a repeated heading id by appending `_2`, `_3`…
     * Strip that before matching, so a second References section still drops.
     * Safe by construction: a real section like `Season_2` strips to `Season`,
     * which is not an appendix id.
     */
    private fun canonicalHeadingId(id: String?): String? = id?.replace(NUMERIC_ID_SUFFIX, "")

    private val NUMERIC_ID_SUFFIX = Regex("_\\d+$")

    // --- Passes 2-4: links, images, clutter ------------------------------
    //
    // The three passes below are each a purely local per-child transform, so
    // process() runs them FUSED in one rebuild (fusedLocalPasses) instead of
    // materializing two intermediate whole trees per article. They remain
    // here, internal, as the executable specification of the donor pass
    // order — FusionEquivalenceTest holds the fused pass equal to their
    // sequential composition on every fixture article.

    internal fun stripLinks(root: Element): Element =
        rebuild(root, 0) { el, depth, recurse ->
            el.copy(
                children = el.children.flatMap { child ->
                    when {
                        // Unwrap: the anchor's children take its place.
                        child is Element && child.name == "a" -> (recurse(child, depth + 1) as Element).children
                        child is Element && isHatnote(child) -> listOf(recurse(keepLinks(child, depth + 1), depth + 1))
                        else -> listOf(recurse(child, depth + 1))
                    }
                },
            )
        }

    /** A pointer note ("For other uses, see …", "Main article: …"): the one place links are followed. */
    private fun isHatnote(el: Element): Boolean = "hatnote" in el.classes || "dablink" in el.classes

    /**
     * [hatnote] with each link to an article turned into an [LINK] element
     * naming that article, so the unwrap that follows leaves it be. Links to
     * anything else (another wiki, a missing page, a help page, this page)
     * stay anchors and unwrap to plain text like every other link.
     */
    private fun keepLinks(hatnote: Element, depth: Int): Element =
        rebuild(hatnote, depth) { el, d, recurse ->
            el.copy(
                children = el.children.map { child ->
                    val target = (child as? Element)?.takeIf { it.name == "a" }?.let(WikiLinks::target)
                    val kept = if (target != null) Element(LINK, mapOf("data-title" to target), (child as Element).children) else child
                    recurse(kept, d + 1)
                },
            )
        }

    internal fun fixImages(root: Element): Element =
        rebuild(root, 0) { el, depth, recurse ->
            el.copy(
                children = el.children.mapNotNull { child ->
                    when {
                        child is Element && child.name == "noscript" ->
                            HtmlNodes.findFirst(child) { it.name == "img" }?.let { fixImg(it) } // promote or drop
                        child is Element && child.name == "img" -> fixImg(child)
                        child is Element && child.name in MEDIA_URL_ATTRS -> recurse(fixMediaAttrs(child), depth + 1)
                        else -> recurse(child, depth + 1)
                    }
                },
            )
        }

    private fun fixImg(img: Element): Element {
        val attrs = LinkedHashMap(img.attrs)
        attrs["src"]?.let { attrs["src"] = normalizeMediaUrl(it) }
        attrs.remove("srcset")
        attrs.remove("data-srcset")
        attrs.remove("style")
        // width/height deliberately KEPT (03 §1.8): aspect-ratio placeholders.
        return img.copy(attrs = attrs)
    }

    /** Media elements whose URL attributes get the same normalization as `img src`. */
    private val MEDIA_URL_ATTRS = mapOf("video" to "poster", "source" to "src")

    /** Normalizes a video poster / media source URL; any other element comes back unchanged. */
    private fun fixMediaAttrs(el: Element): Element {
        val attr = MEDIA_URL_ATTRS[el.name] ?: return el
        val value = el.attrs[attr] ?: return el
        return el.copy(attrs = LinkedHashMap(el.attrs).also { it[attr] = normalizeMediaUrl(value) })
    }

    /**
     * Protocol-relative → https, and Wikimedia's `utm_*` campaign parameters
     * dropped (they tag the source wiki, not the reader, but the tool has no
     * reason to send them). Every other query parameter is kept — Kartographer
     * map URLs carry their markers in `groups=`.
     */
    internal fun normalizeMediaUrl(src: String): String {
        var url = src.trim()
        if (url.startsWith("//")) url = "https:$url"
        val q = url.indexOf('?')
        if (q < 0) return url
        val kept = url.substring(q + 1).split('&').filter { it.isNotEmpty() && !it.startsWith("utm_") }
        return if (kept.isEmpty()) url.substring(0, q) else url.substring(0, q) + "?" + kept.joinToString("&")
    }

    internal fun stripClutter(root: Element): Element =
        rebuild(root, 0) { el, depth, recurse ->
            el.copy(
                children = el.children.mapNotNull { child ->
                    if (child is Element && isClutter(child)) omissionFor(child) else recurse(child, depth + 1)
                },
            )
        }

    private fun isClutter(el: Element): Boolean {
        val classes = el.classes
        // Hatnotes ("Main article: …", "For other uses, see …") and article
        // message boxes are shown, links stripped; "metadata" would drop them.
        if ("hatnote" in classes || "dablink" in classes || "ambox" in classes) return false
        // Inline maintenance tags ("[citation needed]", "[dead link]") are
        // "noprint", but they say something about the sentence they follow.
        if ("Inline-Template" in classes) return false
        if (classes.any { it in CLUTTER_CLASSES }) return true
        return el.name == "sup" && "reference" in classes
    }

    /** The marker a dropped element leaves behind, when it had a visible presence on the page. */
    private fun omissionFor(el: Element): Element? {
        val classes = el.classes
        return when {
            "sidebar" in classes || "vertical-navbox" in classes -> marker("sidebar", sidebarTitle(el))
            "navbox" in classes -> marker("navbox", firstWithClass(el) { it == "navbox-title" }?.let(::visibleText).orEmpty())
            classes.any { it in LINK_BOX_CLASSES } -> marker("links", "")
            else -> null
        }
    }

    /** Sister-project and portal boxes: a box of links, noted as such. */
    private val LINK_BOX_CLASSES = setOf("side-box", "sistersitebox", "portalbox")

    private fun marker(kind: String, label: String): Element =
        Element(OMITTED, mapOf("data-kind" to kind, "data-label" to label))

    /** "Part of a series on" + "Pollution", the way the sidebar heads itself. */
    private fun sidebarTitle(el: Element): String {
        val pre = firstWithClass(el) { it == "sidebar-pretitle" }?.let(::visibleText).orEmpty()
        val title = firstWithClass(el) { it.startsWith("sidebar-title") }?.let(::visibleText).orEmpty()
        return listOf(pre, title).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun firstWithClass(root: Element, test: (String) -> Boolean): Element? =
        HtmlNodes.findFirst(root) { e -> e.classes.any(test) }

    /** Classes whose text is chrome, not a title: edit links, the v·t·e navbar. */
    private val CHROME_CLASSES = setOf("mw-editsection", "navbar", "noprint", "mw-empty-elt")

    /** [el]'s visible text, chrome skipped, whitespace collapsed. */
    private fun visibleText(el: Element): String {
        val sb = StringBuilder()
        val stack = ArrayDeque<HtmlNode>()
        stack.addLast(el)
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is TextNode -> sb.append(n.text)
                is Element -> if (n.classes.none { it in CHROME_CLASSES }) {
                    // A line break or block boundary separates words ("series about" / "Abraham Lincoln").
                    if (n.name in WORD_BREAKS) {
                        sb.append(' ')
                        stack.addLast(TextNode(" ")) // popped after the children: a break on both sides
                    }
                    for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
                }
            }
        }
        return sb.toString().replace(WHITESPACE, " ").trim()
    }

    private val WHITESPACE = Regex("\\s+")

    private val WORD_BREAKS = setOf("br", "div", "p", "li", "td", "th", "tr", "dt", "dd")

    /**
     * Passes 2-4 applied per node in pass order: anchor unwrap first (so an
     * anchor's contents surface at this level exactly as the link pass left
     * them), then image promotion/fixing, then the clutter drop — each rule
     * consulted per child just as the sequential fns consult it, including
     * the promoted-image-then-clutter-check ordering. Equivalence holds for
     * any tree within MAX_DEPTH; past the cap an element keeps its identity
     * but loses its children, mirroring [rebuild], with two knowing
     * approximations on such pathological trees (real articles nest ~30):
     * unwrapped anchors count as a level exactly as the sequential link
     * pass counted them, and a noscript's image search is not
     * depth-truncated first, so the fused pass can keep an image the
     * sequential chain would have discarded.
     */
    internal fun fusedLocalPasses(root: Element): Element =
        root.copy(children = fusedChildren(root.children, 1))

    private fun fusedChildren(children: List<HtmlNode>, depth: Int): List<HtmlNode> {
        val out = ArrayList<HtmlNode>(children.size)
        for (child in children) {
            when {
                child !is Element -> out.add(child)
                child.name == "a" -> {
                    if (depth <= MAX_DEPTH) out.addAll(fusedChildren(child.children, depth + 1))
                }
                child.name == "noscript" -> if (depth <= MAX_DEPTH) {
                    HtmlNodes.findFirst(child) { it.name == "img" }?.let(::fixImg)
                        ?.takeUnless(::isClutter)?.let(out::add)
                }
                child.name == "img" -> if (!isClutter(child)) out.add(fixImg(child))
                isClutter(child) -> omissionFor(child)?.let(out::add)
                depth > MAX_DEPTH -> out.add(fixMediaAttrs(child).copy(children = emptyList()))
                isHatnote(child) -> keepLinks(child, depth).let { kept ->
                    out.add(fixMediaAttrs(kept).copy(children = fusedChildren(kept.children, depth + 1)))
                }
                else -> out.add(fixMediaAttrs(child).copy(children = fusedChildren(child.children, depth + 1)))
            }
        }
        return out
    }

    // --- Pass 5: infobox reflow ----------------------------------------

    private fun reflowInfobox(root: Element): Element {
        val infobox = HtmlNodes.findFirst(root, includeSelf = true) { it.name == "table" && "infobox" in it.classes }
            ?: return root
        val container = HtmlNodes.contentRoot(root)
        val lead = container.children.firstOrNull {
            it is Element && it.name == "p" && hasNonBlankText(it)
        } as Element? ?: return root

        // Single pass over the ORIGINAL tree: rebuilding invalidates reference
        // identity, so removal and insertion must happen in one traversal.
        return rebuild(root, 0) { el, depth, recurse ->
            val out = ArrayList<HtmlNode>(el.children.size + 1)
            for (child in el.children) {
                if (child === infobox) continue
                out.add(recurse(child, depth + 1))
                if (child === lead) out.add(infobox)
            }
            el.copy(children = out)
        }
    }

    private fun hasNonBlankText(el: Element): Boolean {
        val stack = ArrayDeque<HtmlNode>()
        stack.addLast(el)
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is TextNode -> if (n.text.isNotBlank()) return true
                is Element -> n.children.forEach(stack::addLast)
            }
        }
        return false
    }

    // --- Shared walkers -------------------------------------------------

    /**
     * Generic depth-capped rebuild. [fn] receives (element, depth, recurse)
     * and returns the rebuilt element; it decides how children are handled
     * using `recurse`, which re-enters [fn] for element children and returns
     * text nodes unchanged. Beyond MAX_DEPTH children are dropped.
     */
    private fun rebuild(
        root: Element,
        depth: Int,
        fn: (Element, Int, (HtmlNode, Int) -> HtmlNode) -> Element,
    ): Element {
        lateinit var recurse: (HtmlNode, Int) -> HtmlNode
        recurse = { node, d ->
            when (node) {
                is TextNode -> node
                is Element -> if (d > MAX_DEPTH) node.copy(children = emptyList()) else fn(node, d, recurse)
            }
        }
        return fn(root, depth, recurse)
    }

}
