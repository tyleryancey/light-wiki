package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.math.MathLayout
import dev.tyler.cyclopedia.parser.HtmlNode
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlNode.TextNode
import dev.tyler.cyclopedia.parser.HtmlNodes
import dev.tyler.cyclopedia.pipeline.ArticlePipeline
import kotlin.math.roundToInt

/** The parsed, pipeline-cleaned article as an ordered list of blocks. */
data class ArticleDocument(val blocks: List<Block>) {

    /**
     * Every figure in reading order, infobox images included — the order the
     * zoom view swipes through. Video stills count (their poster is an image).
     */
    val figures: List<Block.Figure> by lazy {
        blocks.flatMap { block ->
            when (block) {
                is Block.Figure -> listOf(block)
                is Block.InfoboxCard -> block.entries.mapNotNull { (it as? InfoboxEntry.Media)?.figure }
                else -> emptyList()
            }
        }
    }

    companion object {

        /** Containers whose children are extracted in place. */
        private val TRANSPARENT_CONTAINERS = setOf(
            "div", "section", "center", "main", "article", "dl", "dd",
        )

        /** Inline-level elements: at block level they gather into a paragraph run. */
        private val INLINE_ELEMENTS = setOf(
            "abbr", "b", "bdi", "bdo", "big", "cite", "code", "data", "del", "dfn", "em", "font", "i",
            "ins", "kbd", "mark", "math", "q", "s", "samp", "small", "span", "strong", "sub", "sup",
            "time", "tt", "u", "var", "br", "wbr", "img", ArticlePipeline.LINK,
        )

        /** Depth cap for container recursion (real articles nest ~30 levels). */
        private const val MAX_DEPTH = 64

        /** Line break inside label/value text — survives whitespace collapsing, becomes `\n`. */
        private val LINE = Char(0x2028)

        /** Smallest image (px) an infobox row may show; smaller ones are flags and icons. */
        private const val MIN_MEDIA_PX = 60

        fun from(root: Element): ArticleDocument {
            val container = HtmlNodes.contentRoot(root)
            val blocks = ArrayList<Block>()
            extractBlocks(container.children, blocks, 0)
            return ArticleDocument(mergeOmissions(blocks))
        }

        /** Adjacent omissions become one note: "The See also, References and External links sections …". */
        private fun mergeOmissions(blocks: List<Block>): List<Block> {
            val out = ArrayList<Block>(blocks.size)
            for (b in blocks) {
                val last = out.lastOrNull()
                if (b is Block.Omission && last is Block.Omission) {
                    out[out.lastIndex] = Block.Omission(last.items + b.items)
                } else {
                    out.add(b)
                }
            }
            return out
        }

        private fun note(kind: OmissionKind, label: String = ""): Block = Block.Omission(listOf(Omitted(kind, label)))

        /** An [ArticlePipeline.OMITTED] marker as a note. */
        private fun omissionOf(marker: Element): Block {
            val kind = when (marker.attrs["data-kind"]) {
                "section" -> OmissionKind.SECTION
                "navbox" -> OmissionKind.NAVBOX
                "sidebar" -> OmissionKind.SIDEBAR
                "links" -> OmissionKind.LINKS
                else -> OmissionKind.OTHER
            }
            return note(kind, marker.attrs["data-label"].orEmpty())
        }

        /** Media and elements that show something even without text. */
        private val VISIBLE_MEDIA = setOf("img", "video", "audio", "svg", "canvas")

        /** Elements that never show anything. */
        private val INVISIBLE_ELEMENTS = setOf("style", "script", "link", "meta", "template", "noscript", "map")

        /** Whether [el] would have shown readers something: text, or an image, video, or drawing. */
        private fun hasVisibleContent(el: Element): Boolean {
            val stack = ArrayDeque<HtmlNode>()
            stack.addLast(el)
            while (stack.isNotEmpty()) {
                when (val n = stack.removeLast()) {
                    is TextNode -> if (n.text.isNotBlank()) return true
                    is Element -> {
                        if (n.name in VISIBLE_MEDIA) return true
                        if (n.name in INVISIBLE_ELEMENTS || isHidden(n)) continue
                        n.children.forEach(stack::addLast)
                    }
                }
            }
            return false
        }

        /** An article message box as a banner: the issue and its date, without the call to action. */
        private fun banner(box: Element): Block.Banner? {
            val text = HtmlNodes.findFirst(box) { "mbox-text-span" in it.classes }
                ?: HtmlNodes.findFirst(box) { "mbox-text" in it.classes }
                ?: return null
            val spans = withLineBreaks(inlineSpans(text.children, breaks = true, skipClasses = BANNER_SKIP))
            return spans.takeIf { it.isNotEmpty() }?.let { Block.Banner(it) }
        }

        private val BANNER_SKIP = setOf("hide-when-compact", "mbox-image", "mbox-imageright")

        /** Every text node under [el], whitespace untouched. */
        private fun rawText(el: Element): String = buildString {
            val stack = ArrayDeque<HtmlNode>()
            stack.addLast(el)
            while (stack.isNotEmpty()) {
                when (val n = stack.removeLast()) {
                    is TextNode -> append(n.text)
                    is Element -> for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
                }
            }
        }

        private fun extractBlocks(nodes: List<HtmlNode>, out: MutableList<Block>, depth: Int) {
            if (depth > MAX_DEPTH) return
            val run = ArrayList<HtmlNode>()
            fun flushRun() {
                if (run.isNotEmpty()) extractInlineRun(run, out)
                run.clear()
            }
            for (node in nodes) {
                if (node is TextNode) {
                    run.add(node)
                    continue
                }
                val el = node as Element
                if (el.name in INLINE_ELEMENTS && !HtmlNodes.isHeadingShape(el)) {
                    run.add(el)
                    continue
                }
                flushRun()
                when {
                    isHidden(el) -> {} // a template's hidden widget (Pi's "Animated / Static" switch) shows nothing
                    HtmlNodes.isHeadingShape(el) -> {
                        val h = HtmlNodes.headingOf(el)
                        if (h != null) {
                            val text = inlineText(h)
                            if (text.isNotEmpty()) out.add(Block.Heading(h.name[1].digitToInt(), text))
                        }
                    }
                    el.name == "p" -> extractInlineRun(el.children, out)
                    el.name == "ul" && "gallery" in el.classes -> extractGallery(el, out)
                    el.name == "ul" || el.name == "ol" -> {
                        val items = listItems(el, 0)
                        if (items.isNotEmpty()) out.add(Block.ListBlock(el.name == "ol", items))
                    }
                    el.name == "blockquote" -> {
                        val spans = withLineBreaks(inlineSpans(el.children, lineBreaks = true))
                        if (spans.isNotEmpty()) out.add(Block.Blockquote(spans))
                    }
                    el.name == ArticlePipeline.OMITTED -> out.add(omissionOf(el))
                    el.name == "figure" -> extractFigure(el, out)
                    el.name == "audio" -> out.add(extractAudio(el, caption = null) ?: note(OmissionKind.AUDIO))
                    el.name == "video" -> out.add(mediaFigure(el, caption = null) ?: note(OmissionKind.VIDEO))
                    el.name == "svg" || el.name == "canvas" -> out.add(note(OmissionKind.CHART))
                    el.name == "pre" -> {
                        val text = rawText(el).removePrefix("\n").trimEnd()
                        if (text.isNotBlank()) out.add(Block.Preformatted(text))
                    }
                    el.name == "hr" -> out.add(Block.Divider)
                    el.name == "div" && "timeline-wrapper" in el.classes -> out.add(
                        HtmlNodes.findFirst(el) { it.name == "img" }?.let { figureOf(it, caption = null) }
                            ?: note(OmissionKind.TIMELINE),
                    )
                    el.name == "table" && "ambox" in el.classes -> banner(el)?.let(out::add)
                    el.name == "div" && "thumb" in el.classes -> extractThumb(el, out)
                    // Numbered-equation tables hold one display equation plus
                    // "(Eq.N)" chrome — the math comes out, the table does not.
                    el.name == "table" && "numblk" in el.classes -> numberedEquation(el, out)
                    el.name == "table" && "infobox" in el.classes -> extractInfobox(el)?.let(out::add)
                    el.name == "table" -> extractTable(el)?.let(out::add)
                    el.name == "div" && ("hatnote" in el.classes || "dablink" in el.classes) -> {
                        val spans = inlineSpans(el.children)
                        if (spans.isNotEmpty()) out.add(Block.Hatnote(spans))
                    }
                    el.name == "dt" -> {
                        val spans = inlineSpans(el.children).map { it.copy(bold = true) }
                        if (spans.isNotEmpty()) out.add(Block.Paragraph(spans))
                    }
                    el.name in TRANSPARENT_CONTAINERS -> extractBlocks(el.children, out, depth + 1)
                    // An unknown block that would have shown something is noted, not dropped unannounced.
                    hasVisibleContent(el) -> out.add(note(OmissionKind.OTHER, el.name))
                }
            }
            flushRun()
        }

        // --- Paragraph runs and display math ---

        /**
         * A run of inline content (a `<p>`'s children, or text and inline
         * elements sitting directly in a container such as `<dd>`). Display
         * equations split it: prose segments become Paragraphs and each
         * equation an Equation block (or a Notice when it cannot be drawn),
         * in document order.
         */
        private fun extractInlineRun(nodes: List<HtmlNode>, out: MutableList<Block>) {
            val segment = ArrayList<HtmlNode>()
            fun flush() {
                if (segment.isEmpty()) return
                val spans = withLineBreaks(inlineSpans(segment, lineBreaks = true))
                if (spans.isNotEmpty()) out.add(Block.Paragraph(spans))
                segment.clear()
            }
            for (child in nodes) {
                val display = displayMathIn(child)
                if (display != null) {
                    flush()
                    out.add(equationBlock(display))
                } else {
                    segment.add(child)
                }
            }
            flush()
        }

        /** [node] itself when it is a display `<math>`, or the display `<math>` a bare wrapper span holds. */
        private fun displayMathIn(node: HtmlNode): Element? {
            var el = node as? Element ?: return null
            var hops = 0
            while (el.name == "span" && hops++ < 8) {
                val kids = el.children.filter { it !is TextNode || it.text.isNotBlank() }
                el = kids.singleOrNull() as? Element ?: return null
            }
            return el.takeIf { it.name == "math" && MathLinear.isDisplay(it) }
        }

        /** Display math the layout can draw becomes an equation; anything else leaves a note in its place. */
        private fun equationBlock(math: Element): Block {
            if (!MathLayout.supports(math)) return Block.Notice(Notices.EQUATION)
            val spans = MathLinear.spans(math)?.map { it.copy(math = true) }.orEmpty()
            return Block.Equation(spans, Formula(math, display = true, text = MathLinear.reading(math)))
        }

        /**
         * Inline math: flat formulas stay text (so they wrap with the sentence)
         * in the math face; stacked ones become one drawn formula; anything the
         * layout cannot draw becomes a muted bracketed note.
         */
        private fun inlineMath(math: Element, bold: Boolean): List<InlineSpan> {
            if (!MathLayout.supports(math)) return listOf(InlineSpan(Notices.INLINE_EQUATION, italic = true, muted = true))
            if (!MathLayout.needs2D(math)) {
                MathLinear.spans(math, bold)?.let { spans -> return spans.map { it.copy(math = true) } }
            }
            val reading = MathLinear.reading(math)
            return listOf(InlineSpan(reading, formula = Formula(math, display = MathLinear.isDisplay(math), text = reading)))
        }

        /**
         * A {{NumBlk}} table: its equations, the last carrying the block's
         * number ("(Eq.1)") — the text of the last cell that holds no math,
         * parenthesized as the page shows it.
         */
        private fun numberedEquation(table: Element, out: MutableList<Block>) {
            val start = out.size
            extractMathWithin(table, out)
            if (out.size == start) return
            val label = cellsOf(table)
                .lastOrNull { cell -> HtmlNodes.findFirst(cell) { it.name == "math" } == null }
                ?.let(::inlineText)
                ?.takeIf { it.isNotEmpty() }
                ?: return
            val shown = if (label.startsWith("(") && label.endsWith(")")) label else "($label)"
            out[out.lastIndex] = when (val last = out.last()) {
                is Block.Equation -> last.copy(label = shown)
                is Block.Notice -> Block.Notice("${last.text} $shown")
                else -> last
            }
        }

        /** The `<td>`s under [root], document order; a cell's own contents are not searched for more. */
        private fun cellsOf(root: Element): List<Element> {
            val cells = ArrayList<Element>()
            val stack = ArrayDeque<HtmlNode>()
            for (i in root.children.indices.reversed()) stack.addLast(root.children[i])
            while (stack.isNotEmpty()) {
                val n = stack.removeLast() as? Element ?: continue
                if (n.name == "td") {
                    cells.add(n)
                    continue
                }
                for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
            }
            return cells
        }

        /** Every `<math>` under [root] (document order, iterative) as an equation block. */
        private fun extractMathWithin(root: Element, out: MutableList<Block>) {
            val stack = ArrayDeque<HtmlNode>()
            for (i in root.children.indices.reversed()) stack.addLast(root.children[i])
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                if (n !is Element) continue
                if (n.name == "math") {
                    out.add(equationBlock(n))
                    continue // never descend into an equation
                }
                for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
            }
        }

        // --- Lists ---

        /** Items of [list]; nested lists keep their own depth (bounded by MAX_DEPTH). */
        private fun listItems(list: Element, depth: Int): List<ListItem> {
            val items = ArrayList<ListItem>()
            for (child in list.children) {
                if (child !is Element || child.name != "li") continue
                val spans = inlineSpans(child.children, excludeNestedLists = true)
                var childrenOrdered = false
                val children = ArrayList<ListItem>()
                if (depth < MAX_DEPTH) {
                    for (nested in nestedLists(child)) {
                        childrenOrdered = nested.name == "ol"
                        children.addAll(listItems(nested, depth + 1))
                    }
                }
                if (spans.isNotEmpty() || children.isNotEmpty()) {
                    items.add(ListItem(spans, children, childrenOrdered))
                }
            }
            return items
        }

        /** Lists nested under [li], found through wrapper elements but not inside other lists or galleries. */
        private fun nestedLists(li: Element): List<Element> {
            val found = ArrayList<Element>()
            val stack = ArrayDeque<HtmlNode>()
            for (i in li.children.indices.reversed()) stack.addLast(li.children[i])
            var steps = 0
            while (stack.isNotEmpty() && steps++ < 10_000) {
                val n = stack.removeLast() as? Element ?: continue
                if (n.name == "ul" || n.name == "ol") {
                    if ("gallery" !in n.classes) found.add(n)
                    continue
                }
                for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
            }
            return found
        }

        // --- Figures, galleries, audio ---

        private fun extractFigure(figure: Element, out: MutableList<Block>) {
            val caption = HtmlNodes.findFirst(figure) { it.name == "figcaption" }
                ?.let { inlineText(it).takeIf(String::isNotEmpty) }
            mediaOrNote(figure, caption, out)
        }

        /**
         * The older thumb markup some templates still emit. A multiple-image
         * box shows every picture with its own caption, the shared caption
         * under the last one; a location map keeps all its pins and names the
         * places; any other thumb is one figure.
         */
        private fun extractThumb(thumb: Element, out: MutableList<Block>) {
            val singles = elementsWithClass(thumb, "tsingle")
            if (singles.isNotEmpty()) {
                val shared = HtmlNodes.findFirst(thumb, skip = { "tsingle" in it.classes }) { "thumbcaption" in it.classes }
                    ?.let(::captionText)
                singles.forEachIndexed { i, single ->
                    val own = HtmlNodes.findFirst(single) { "thumbcaption" in it.classes }?.let(::captionText)
                    mediaOrNote(single, if (i == singles.lastIndex) joinCaptions(own, shared) else own, out)
                }
                return
            }
            val caption = HtmlNodes.findFirst(thumb) { "thumbcaption" in it.classes }?.let(::captionText)
            if ("locmap" in thumb.classes) {
                val pins = elementsWithClass(thumb, "od")
                if (pins.isNotEmpty()) locationMap(thumb, pins, caption)?.let { out.add(it); return }
            }
            mediaOrNote(thumb, caption, out)
        }

        /** A location map: its picture, a dot per pin, and the pins' names after the caption. */
        private fun locationMap(thumb: Element, pins: List<Element>, caption: String?): Block.Figure? {
            val img = HtmlNodes.findFirst(thumb, skip = { "od" in it.classes }) { it.name == "img" } ?: return null
            val markers = pins.mapNotNull { markerOf(it.attrs["style"]) }
            val names = pins.mapNotNull { pin ->
                HtmlNodes.findFirst(pin) { it.classes.any { c -> c in PIN_LABELS } }?.let(::captionText)
            }
            val marked = names.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Marked: ", postfix = ".")
            return figureOf(img, joinCaptions(caption, marked), markers)
        }

        /** Where a location map sets a pin's name: left, right, above, below. */
        private val PIN_LABELS = setOf("pl", "pr", "pt", "pb")

        private fun captionText(el: Element): String? = inlineText(el).takeIf(String::isNotEmpty)

        /** Two captions as one, a full stop between them when the first has none. */
        private fun joinCaptions(first: String?, second: String?): String? = when {
            first == null -> second
            second == null -> first
            first.last() in ".!?" -> "$first $second"
            else -> "$first. $second"
        }

        /** Elements under [root] carrying [cls], document order; a match is not searched inside. */
        private fun elementsWithClass(root: Element, cls: String): List<Element> {
            val found = ArrayList<Element>()
            val stack = ArrayDeque<HtmlNode>()
            for (i in root.children.indices.reversed()) stack.addLast(root.children[i])
            while (stack.isNotEmpty()) {
                val n = stack.removeLast() as? Element ?: continue
                if (cls in n.classes) {
                    found.add(n)
                    continue
                }
                for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
            }
            return found
        }

        /** What [root] shows — a sound, a picture, a video still — or a note saying what was there. */
        private fun mediaOrNote(root: Element, caption: String?, out: MutableList<Block>) {
            HtmlNodes.findFirst(root) { it.name == "audio" }?.let { audio ->
                out.add(extractAudio(audio, caption) ?: note(OmissionKind.AUDIO))
                return
            }
            val media = mediaFigure(root, caption)
            when {
                media != null -> out.add(media)
                HtmlNodes.findFirst(root) { it.name == "video" } != null -> out.add(note(OmissionKind.VIDEO))
                hasVisibleContent(root) -> out.add(note(OmissionKind.OTHER, "figure"))
            }
        }

        /** The image (or video still, or map) inside [root] as a Figure, or null. */
        private fun mediaFigure(root: Element, caption: String?): Block.Figure? {
            (root.takeIf { it.name == "video" } ?: HtmlNodes.findFirst(root) { it.name == "video" })?.let { video ->
                val poster = video.attrs["poster"]?.takeIf { it.isNotBlank() } ?: return null
                return Block.Figure(
                    src = poster,
                    width = video.attrs["width"]?.toIntOrNull(),
                    height = video.attrs["height"]?.toIntOrNull(),
                    caption = caption,
                    kind = FigureKind.VIDEO_STILL,
                )
            }
            val img = HtmlNodes.findFirst(root) { it.name == "img" } ?: return null
            return figureOf(img, caption)
        }

        private fun figureOf(img: Element, caption: String?, markers: List<Marker> = emptyList()): Block.Figure? {
            val src = img.attrs["src"]?.takeIf { it.isNotBlank() } ?: return null
            return Block.Figure(
                src = src,
                width = img.attrs["width"]?.toIntOrNull(),
                height = img.attrs["height"]?.toIntOrNull(),
                caption = caption,
                kind = if (isMapSrc(src)) FigureKind.MAP else FigureKind.IMAGE,
                markers = markers,
                alt = img.attrs["alt"]?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        private fun isMapSrc(src: String): Boolean = src.startsWith("https://maps.wikimedia.org/")

        /** One figure per gallery box, in order — a gallery is a vertical stack, never a carousel. */
        private fun extractGallery(gallery: Element, out: MutableList<Block>) {
            for (child in gallery.children) {
                if (child !is Element || child.name != "li" || "gallerybox" !in child.classes) continue
                val thumb = HtmlNodes.findFirst(child) { "thumb" in it.classes } ?: continue
                val caption = HtmlNodes.findFirst(child) { "gallerytext" in it.classes }
                    ?.let { inlineText(it).takeIf(String::isNotEmpty) }
                mediaOrNote(thumb, caption, out)
            }
        }

        /**
         * A Commons audio element: prefers the MP3 transcode, then Ogg, then
         * whatever source comes first. The title is the file name without its
         * extension.
         */
        private fun extractAudio(audio: Element, caption: String?): Block.Audio? {
            val sources = audio.children.filterIsInstance<Element>()
                .filter { it.name == "source" }
                .mapNotNull { s -> s.attrs["src"]?.takeIf { it.isNotBlank() }?.let { it to (s.attrs["type"] ?: "") } }
            val src = sources.firstOrNull { (url, type) -> type.startsWith("audio/mpeg") || url.endsWith(".mp3") }?.first
                ?: sources.firstOrNull { (url, type) ->
                    type.startsWith("audio/ogg") || url.endsWith(".ogg") || url.endsWith(".oga")
                }?.first
                ?: sources.firstOrNull()?.first
                ?: audio.attrs["src"]?.takeIf { it.startsWith("https://") }
                ?: return null
            val title = audio.attrs["data-mwtitle"]
                ?.replace('_', ' ')
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
                ?: "Audio"
            val duration = audio.attrs["data-durationhint"]?.toDoubleOrNull()?.roundToInt()
            return Block.Audio(src, title, caption, duration)
        }

        // --- Infobox ---

        private fun extractInfobox(table: Element): Block.InfoboxCard? {
            var title = HtmlNodes.findFirst(table) { it.name == "caption" }
                ?.let { inlineText(it).takeIf(String::isNotEmpty) }
            val trs = tableRows(table).filterNot(::isHidden)

            // enwiki spelling: <th scope="row"> label, <td> value. Some wikis
            // (de's Chemiebox) spell the same pair as two plain <td>s — a
            // fallback only for tables with NO <th> labels at all, scoped per
            // table: a two-cell row inside a table that uses <th> labels is a
            // data row (fr-mercure-chimie's ionization energies) and must not
            // be reinterpreted.
            val hasHeaderLabels = trs.any { headerLabelPair(it) != null }
            val entries = ArrayList<InfoboxEntry>()
            for (tr in trs) {
                val pair = if (hasHeaderLabels) headerLabelPair(tr) else twoTdPair(tr)
                if (pair != null) {
                    val label = inlineText(pair.first)
                    val value = inlineText(pair.second, breaks = true)
                    if (label.isNotEmpty() && value.isNotEmpty()) {
                        entries.add(InfoboxEntry.Row(label, value))
                        continue
                    }
                    // An empty value may still be an image (a signature, a seal).
                }
                val media = infoboxMedia(tr)
                if (media != null) {
                    entries.add(InfoboxEntry.Media(media))
                    continue
                }
                val cells = tr.children.filterIsInstance<Element>().filter { it.name == "th" || it.name == "td" }
                val single = cells.singleOrNull() ?: continue
                if (single.name != "th") continue
                val text = inlineText(single, breaks = true)
                if (text.isEmpty()) continue
                if ("infobox-above" in single.classes && title == null) title = text
                else entries.add(InfoboxEntry.Header(text))
            }
            if (entries.none { it is InfoboxEntry.Row || it is InfoboxEntry.Media }) return null
            return Block.InfoboxCard(title, entries)
        }

        private fun headerLabelPair(tr: Element): Pair<Element, Element>? {
            val th = tr.children.firstOrNull { it is Element && it.name == "th" } as Element? ?: return null
            val td = tr.children.firstOrNull { it is Element && it.name == "td" } as Element? ?: return null
            return th to td
        }

        /** Only fires on EXACTLY two `<td>` children: a third cell makes it a data row. */
        private fun twoTdPair(tr: Element): Pair<Element, Element>? {
            val tds = tr.children.filterIsInstance<Element>().filter { it.name == "td" }
            return if (tds.size == 2) tds[0] to tds[1] else null
        }

        /**
         * An infobox row that is an image: the largest image in it (flags and
         * icons are too small to count), its `.infobox-caption`, and — for a
         * locator map — the pin's position from the `.od` overlay's style.
         */
        private fun infoboxMedia(tr: Element): Block.Figure? {
            var best: Element? = null
            var bestWidth = -1
            val stack = ArrayDeque<HtmlNode>()
            for (i in tr.children.indices.reversed()) stack.addLast(tr.children[i])
            var steps = 0
            while (stack.isNotEmpty() && steps++ < 5_000) {
                val n = stack.removeLast() as? Element ?: continue
                if (n.name == "img") {
                    val src = n.attrs["src"].orEmpty()
                    val width = n.attrs["width"]?.toIntOrNull() ?: 0
                    if ((width >= MIN_MEDIA_PX || isMapSrc(src)) && width > bestWidth) {
                        best = n
                        bestWidth = width
                    }
                    continue
                }
                for (i in n.children.indices.reversed()) stack.addLast(n.children[i])
            }
            val img = best ?: return null
            val caption = HtmlNodes.findFirst(tr) { "infobox-caption" in it.classes }
                ?.let { inlineText(it).takeIf(String::isNotEmpty) }
            val marker = HtmlNodes.findFirst(tr) { "od" in it.classes }?.let { markerOf(it.attrs["style"]) }
            val figure = figureOf(img, caption, listOfNotNull(marker)) ?: return null
            // A Kartographer caption calls the map interactive; here it is a still picture.
            return if (figure.kind == FigureKind.MAP) figure.copy(caption = figure.caption?.let(::stillMapCaption)) else figure
        }

        private fun stillMapCaption(caption: String): String =
            if (caption.startsWith("Interactive map", ignoreCase = true)) "Map" + caption.substring("Interactive map".length) else caption

        private val PERCENT = Regex("""(top|left)\s*:\s*(-?[0-9.]+)%""")

        private fun markerOf(style: String?): Marker? {
            if (style == null) return null
            val values = PERCENT.findAll(style).associate { it.groupValues[1] to it.groupValues[2].toFloatOrNull() }
            val x = values["left"] ?: return null
            val y = values["top"] ?: return null
            return Marker((x / 100f).coerceIn(0f, 1f), (y / 100f).coerceIn(0f, 1f))
        }

        // --- Tables ---

        private fun extractTable(table: Element): Block.Table? {
            val caption = table.children.firstOrNull { it is Element && it.name == "caption" }
                ?.let { inlineText(it as Element).takeIf(String::isNotEmpty) }
            val rows = tableRows(table).filterNot(::isHidden).map { tr ->
                tr.children.filterIsInstance<Element>()
                    .filter { it.name == "td" || it.name == "th" }
                    .map { cell ->
                        TableCell(
                            text = inlineText(cell, breaks = true),
                            header = cell.name == "th",
                            colSpan = spanOf(cell.attrs["colspan"]),
                            rowSpan = spanOf(cell.attrs["rowspan"]),
                            shade = TableGrid.shade(cell.attrs["style"], cell.attrs["bgcolor"]),
                        )
                    }
            }.filter { it.isNotEmpty() }
            if (rows.isEmpty() || rows.all { row -> row.all { it.text.isEmpty() && it.shade == null } }) return null
            return Block.Table(caption, rows)
        }

        private fun spanOf(attr: String?): Int = attr?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1

        /** Direct rows of [table]: tr children of the table and of its row-group children. */
        private fun tableRows(table: Element): List<Element> {
            val rows = ArrayList<Element>()
            for (child in table.children) {
                if (child !is Element) continue
                when (child.name) {
                    "tr" -> rows.add(child)
                    "tbody", "thead", "tfoot" -> for (tr in child.children) {
                        if (tr is Element && tr.name == "tr") rows.add(tr)
                    }
                }
            }
            return rows
        }

        private fun isHidden(el: Element): Boolean =
            el.attrs["style"]?.replace(WHITESPACE_RUN, "")?.contains("display:none", ignoreCase = true) == true

        // --- Inline spans ---

        private class Frame(
            val node: HtmlNode,
            val bold: Boolean,
            val italic: Boolean,
            val script: Script,
            val hlist: Boolean,
            /** Inside a `<span>`: a `<br>` there stacks a template's sub/superscripts, it is not a line break. */
            val inSpan: Boolean = false,
            /** Inside a {{math}}/{{mvar}} template (`span.texhtml`): set in the math face, as Wikipedia does. */
            val math: Boolean = false,
            /** Inside an inline maintenance tag ("[citation needed]"): an aside, shown muted. */
            val muted: Boolean = false,
            /** Inside a hatnote link: the article it opens. */
            val link: String? = null,
        )

        /** Block-ish elements that start a new line in label/value text. */
        private val LINE_STARTERS = setOf("div", "p", "dt", "dd", "tr")

        /**
         * Collects styled text pieces under [nodes] in document order —
         * iterative, with style state carried on the stack. `<math>`
         * contributes its linearized form (or an "[equation not shown]" note);
         * `<sup>`/`<sub>` set the baseline; stray inline images contribute
         * nothing. With [breaks], list items, `<br>` and block boundaries
         * become line breaks — or " · " between items of a horizontal list.
         */
        private fun inlineSpans(
            nodes: List<HtmlNode>,
            excludeNestedLists: Boolean = false,
            breaks: Boolean = false,
            lineBreaks: Boolean = false,
            skipClasses: Set<String> = emptySet(),
        ): List<InlineSpan> {
            val pieces = ArrayList<InlineSpan>()
            val stack = ArrayDeque<Frame>()

            fun push(
                children: List<HtmlNode>,
                f: Frame,
                bold: Boolean = f.bold,
                italic: Boolean = f.italic,
                script: Script = f.script,
                hlist: Boolean = f.hlist,
                inSpan: Boolean = f.inSpan,
                math: Boolean = f.math,
                muted: Boolean = f.muted,
                link: String? = f.link,
            ) {
                for (i in children.indices.reversed()) {
                    stack.addLast(Frame(children[i], bold, italic, script, hlist, inSpan, math, muted, link))
                }
            }

            for (i in nodes.indices.reversed()) {
                stack.addLast(Frame(nodes[i], bold = false, italic = false, script = Script.NONE, hlist = false))
            }
            while (stack.isNotEmpty()) {
                val frame = stack.removeLast()
                when (val n = frame.node) {
                    is TextNode -> pieces.add(
                        InlineSpan(n.text, frame.bold, frame.italic, frame.script, muted = frame.muted, math = frame.math, link = frame.link),
                    )
                    is Element -> {
                        val hlist = frame.hlist || "hlist" in n.classes
                        when {
                            // Hidden microformat spans (bday etc.) must not leak as text.
                            isHidden(n) -> {}
                            skipClasses.isNotEmpty() && n.classes.any { it in skipClasses } -> {}
                            n.name == "b" || n.name == "strong" -> push(n.children, frame, bold = true, hlist = hlist)
                            n.name == "i" || n.name == "em" -> push(n.children, frame, italic = true, hlist = hlist)
                            "texhtml" in n.classes -> push(
                                n.children, frame, italic = frame.italic || "mvar" in n.classes, hlist = hlist,
                                inSpan = true, math = true,
                            )
                            "Inline-Template" in n.classes -> push(
                                n.children, frame, script = if (n.name == "sup") Script.SUPER else frame.script,
                                hlist = hlist, muted = true,
                            )
                            n.name == "sup" -> push(n.children, frame, script = Script.SUPER, hlist = hlist)
                            n.name == "sub" -> push(n.children, frame, script = Script.SUB, hlist = hlist)
                            n.name == "math" -> pieces.addAll(
                                inlineMath(n, frame.bold).map { if (frame.link != null) it.copy(link = frame.link) else it },
                            )
                            n.name == ArticlePipeline.LINK -> push(n.children, frame, hlist = hlist, link = n.attrs["data-title"])
                            n.name == ArticlePipeline.OMITTED -> {
                                val line = (omissionOf(n) as Block.Omission).lines.joinToString(" ")
                                pieces.add(InlineSpan("[$line]", italic = true, muted = true))
                            }
                            n.name == "img" || n.name == "audio" || n.name == "video" -> {}
                            n.name == "br" -> {
                                val newLine = breaks || (lineBreaks && !frame.inSpan)
                                pieces.add(
                                    InlineSpan(
                                        if (newLine) "$LINE" else " ", frame.bold, frame.italic,
                                        muted = frame.muted, math = frame.math, link = frame.link,
                                    ),
                                )
                            }
                            (n.name == "ul" || n.name == "ol") && (excludeNestedLists || "gallery" in n.classes) -> {}
                            breaks && (n.name == "ul" || n.name == "ol") -> {
                                val items = n.children.filterIsInstance<Element>().filter { it.name == "li" }
                                val separator = if (hlist) " · " else "$LINE"
                                for (j in items.indices.reversed()) {
                                    stack.addLast(
                                        Frame(items[j], frame.bold, frame.italic, frame.script, hlist, frame.inSpan, frame.math, frame.muted),
                                    )
                                    if (j > 0) {
                                        stack.addLast(
                                            Frame(TextNode(separator), frame.bold, frame.italic, Script.NONE, hlist, frame.inSpan, frame.math, frame.muted),
                                        )
                                    }
                                }
                                if (!hlist) pieces.add(InlineSpan("$LINE"))
                            }
                            breaks && n.name in LINE_STARTERS -> {
                                if (!hlist) pieces.add(InlineSpan("$LINE"))
                                push(n.children, frame, hlist = hlist)
                            }
                            else -> push(n.children, frame, hlist = hlist, inSpan = frame.inSpan || n.name == "span")
                        }
                    }
                }
            }
            return mergeAndClean(pieces)
        }

        private val WHITESPACE_RUN = Regex("[ \t\n\r]+")

        private fun mergeAndClean(pieces: List<InlineSpan>): List<InlineSpan> {
            if (pieces.isEmpty()) return emptyList()
            // Merge adjacent same-style pieces, accumulating each run in one
            // StringBuilder — re-concatenating per piece was O(run²) over the
            // long same-style runs link stripping produces.
            val merged = ArrayList<InlineSpan>()
            val run = StringBuilder(pieces[0].text)
            var style = pieces[0].copy(text = "")
            for (i in 1 until pieces.size) {
                val p = pieces[i]
                val sameStyle = p.bold == style.bold && p.italic == style.italic && p.script == style.script &&
                    p.muted == style.muted && p.math == style.math && p.link == style.link &&
                    p.formula == null && style.formula == null
                if (sameStyle) {
                    run.append(p.text)
                } else {
                    merged.add(style.copy(text = run.toString()))
                    run.setLength(0)
                    run.append(p.text)
                    style = p.copy(text = "")
                }
            }
            merged.add(style.copy(text = run.toString()))
            // Collapse whitespace runs; trim the outer edges of the whole run.
            val spans = merged.map { it.copy(text = WHITESPACE_RUN.replace(it.text, " ")) }.toMutableList()
            spans[0] = spans[0].copy(text = spans[0].text.trimStart())
            val lastIdx = spans.size - 1
            spans[lastIdx] = spans[lastIdx].copy(text = spans[lastIdx].text.trimEnd())
            // Whitespace on both sides of a style boundary would render as a
            // double space (HTML collapses across elements) — M3 review finding 5.
            for (i in 1 until spans.size) {
                if (spans[i - 1].text.endsWith(" ") && spans[i].text.startsWith(" ")) {
                    spans[i] = spans[i].copy(text = spans[i].text.trimStart())
                }
            }
            return spans.filter { it.text.isNotEmpty() }
        }

        private val LINE_RUN = Regex("[ \t]*$LINE[$LINE \t]*")

        /**
         * Spans whose `<br>` line breaks become `\n`: runs collapse to one
         * break (a blank line between verses reads as one), never at either end.
         */
        private fun withLineBreaks(spans: List<InlineSpan>): List<InlineSpan> {
            if (spans.none { LINE in it.text }) return spans
            val out = spans.map { it.copy(text = LINE_RUN.replace(it.text, "$LINE")) }.toMutableList()
            for (i in 1 until out.size) {
                if (out[i - 1].text.endsWith(LINE)) out[i] = out[i].copy(text = out[i].text.trimStart(' ', LINE))
            }
            out[0] = out[0].copy(text = out[0].text.trimStart(' ', LINE))
            out[out.lastIndex] = out.last().copy(text = out.last().text.trimEnd(' ', LINE))
            return out.map { it.copy(text = it.text.replace(LINE, '\n')) }.filter { it.text.isNotEmpty() }
        }

        /**
         * Single trimmed, whitespace-collapsed text of [el]'s inline content.
         * With [breaks], line breaks survive as `\n` (never doubled, never at
         * either end). Plain text has no styling, so super- and subscripts
         * fall back to Unicode script characters where they exist.
         */
        private fun inlineText(el: Element, breaks: Boolean = false): String {
            val text = inlineSpans(el.children, breaks = breaks).joinToString("") { span ->
                if (span.muted) return@joinToString span.text
                when (span.script) {
                    Script.SUPER -> scriptText(span.text, SUPERS, "^")
                    Script.SUB -> scriptText(span.text, SUBS, "_")
                    Script.NONE -> span.text
                }
            }
            return LINE_RUN.replace(text, "\n").trim('\n', ' ')
        }

        private const val PLAIN = "0123456789+-=()ni"
        private const val SUPERS = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ"
        private const val SUBS = "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₙᵢ"

        /**
         * [text] in Unicode script characters when every character has one;
         * a short lowercase run (an ordinal's "st", French "er") as-is; anything
         * else after a [marker] ("^", "_"), parenthesized when longer than one
         * character.
         */
        private fun scriptText(text: String, table: String, marker: String): String {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return text
            val mapped = StringBuilder()
            for (c in trimmed) {
                val i = PLAIN.indexOf(if (c == '−') '-' else c)
                if (i < 0) {
                    return when {
                        trimmed.length <= 3 && trimmed.all { it in 'a'..'z' } -> trimmed
                        trimmed.length == 1 -> marker + trimmed
                        else -> "$marker($trimmed)"
                    }
                }
                mapped.append(table[i])
            }
            return mapped.toString()
        }
    }
}
