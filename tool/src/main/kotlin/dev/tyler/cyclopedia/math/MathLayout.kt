package dev.tyler.cyclopedia.math

import dev.tyler.cyclopedia.parser.HtmlNode
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlNode.TextNode
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Lays MathML out in two dimensions: fractions stacked on the math axis,
 * scripts and limits where TeX puts them, radicals and delimiters drawn to
 * the height of what they enclose, accents and braces over their base, and
 * tables (matrices, cases, aligned systems) on a grid.
 *
 * The rules are TeX's (The TeXbook, Appendix G), simplified, with Computer
 * Modern's font parameters expressed in em. Glyph sizes come from
 * [MathMetrics], so the same code runs on the phone and in JVM tests.
 *
 * Anything it cannot draw faithfully (an element it does not know, an error
 * node, a forced line break inside a formula) makes [layout] return null,
 * and the reader leaves a note in its place instead of a wrong picture.
 */
object MathLayout {

    /** Wide display math shrinks to this share of its size, then scrolls. */
    const val MIN_DISPLAY_SCALE = 0.7f

    fun isDisplay(math: Element): Boolean =
        math.attrs["display"] == "block" || "mwe-math-element-block" in math.classes

    /** The scale a display formula [natural] px wide is drawn at in [available] px. */
    fun displayScale(natural: Float, available: Float): Float =
        if (natural <= available || natural <= 0f || available <= 0f) 1f
        else max(MIN_DISPLAY_SCALE, available / natural)

    /**
     * True when [layout] draws [math]: every element is one this layout
     * knows, fractions and roots have both their parts, and nothing nests
     * deeper than the layout goes. Extraction asks this, so a formula it
     * keeps never fails at draw time.
     */
    fun supports(math: Element): Boolean {
        val stack = ArrayDeque<Pair<Element, Int>>()
        stack.addLast(math to 0)
        while (stack.isNotEmpty()) {
            val (el, depth) = stack.removeLast()
            if (el.name in SKIP_SUBTREE) continue
            if (depth > MAX_DEPTH || !supported(el)) return false
            if (el.name in TWO_PART && el.elementChildren().size != 2) return false
            for (c in el.children) if (c is Element) stack.addLast(c to depth + 1)
        }
        return true
    }

    /**
     * True when one line of styled text would misdraw [math]: anything stacked
     * (fractions, roots, tables, limits, wide accents, braces), a delimiter at
     * a set size, a script on a script, or both scripts on one base.
     */
    fun needs2D(math: Element): Boolean = stacked(math, 0, inScript = false)

    /** [math] laid out at [sizePx], or null when it holds something this layout cannot draw. */
    fun layout(math: Element, sizePx: Float, metrics: MathMetrics, display: Boolean = isDisplay(math)): MathBox? {
        if (sizePx <= 0f || !supports(math)) return null
        return try {
            Engine(metrics).row(math.elementChildren(), Ctx(sizePx, 0, display, false, null, 1f), 0)
        } catch (e: Unsupported) {
            null
        }
    }

    // --- Flat or not ------------------------------------------------------------

    private fun stacked(el: Element, depth: Int, inScript: Boolean): Boolean {
        if (depth > MAX_DEPTH) return true
        if (el.name in SKIP_SUBTREE) return false
        val kids = el.elementChildren()
        when (el.name) {
            in ALWAYS_2D -> return true
            "mo" -> return el.attrs["minsize"] != null
            "mpadded" -> if (el.attrs["voffset"] != null) return true
            "mstyle" -> if (el.attrs["mathsize"] != null) return true
            "msub", "msup" -> return inScript || scriptNeeds2D(kids, depth)
            "munder", "mover" -> {
                val base = kids.getOrNull(0) ?: return false
                val mark = kids.getOrNull(1) ?: return false
                val mo = unwrapMo(base)
                if (mo != null && movable(mo)) return inScript || scriptNeeds2D(kids, depth)
                if (el.name == "mover") {
                    val accent = operatorText(mark)
                    val flat = accent != null &&
                        (accent in LINE_MARKS || (accent in SPACING_ACCENT && isSingleToken(base)))
                    if (flat) return stacked(base, depth + 1, inScript)
                }
                return true
            }
        }
        return kids.any { stacked(it, depth + 1, inScript) }
    }

    /** A base with one script stays flat unless the base or the script is itself scripted or stacked. */
    private fun scriptNeeds2D(kids: List<Element>, depth: Int): Boolean {
        val base = kids.getOrNull(0) ?: return false
        if (unwrap(base).name in SCRIPTED || stacked(base, depth + 1, inScript = false)) return true
        return kids.drop(1).any { stacked(it, depth + 1, inScript = true) }
    }

    private fun supported(el: Element): Boolean = when (el.name) {
        !in KNOWN -> false
        "mspace", "mo" -> el.attrs["linebreak"].let { it == null || it !in FORCED_BREAKS }
        "menclose" -> notations(el).all { it in NOTATIONS }
        else -> true
    }

    private fun notations(el: Element): List<String> =
        (el.attrs["notation"]?.trim()?.takeIf { it.isNotEmpty() } ?: "longdiv").split(WS)

    // --- Context ------------------------------------------------------------------

    private class Unsupported : RuntimeException(null, null, false, false)

    private enum class Cls { ORD, OP, BIN, REL, OPEN, CLOSE, PUNCT, INNER }

    private data class Ctx(
        val base: Float,
        val level: Int,
        val display: Boolean,
        val muted: Boolean,
        val variant: String?,
        val scale: Float,
    ) {
        val size: Float get() = base * scale * LEVEL_SCALE[min(level, LEVEL_SCALE.size - 1)]
        val axis: Float get() = AXIS * size
        val rule: Float get() = max(1f, RULE * size)
        fun script(by: Int = 1) = copy(level = level + by, display = false)
    }

    /** Accumulates placed boxes and tracks the extent above and below the baseline. */
    private class HBuilder {
        val ops = ArrayList<MathOp>()
        var x = 0f
        var ascent = 0f
        var descent = 0f

        fun space(w: Float) {
            x += w
        }

        fun add(b: MathBox) {
            place(b, x, 0f)
            x += b.width
        }

        fun place(b: MathBox, px: Float, dy: Float) {
            ops.addAll(b.moved(px, dy))
            ascent = max(ascent, b.ascent - dy)
            descent = max(descent, b.descent + dy)
        }

        fun rule(x: Float, top: Float, w: Float, h: Float, muted: Boolean) {
            ops.add(MathOp.Rule(x, top, w, h, muted))
            ascent = max(ascent, -top)
            descent = max(descent, top + h)
        }

        fun stroke(points: FloatArray, width: Float, muted: Boolean) {
            val s = MathOp.Stroke(points, width, muted)
            ops.add(s)
            ascent = max(ascent, -s.minY + width / 2f)
            descent = max(descent, s.maxY + width / 2f)
        }

        fun build(width: Float = x) = MathBox(width, ascent, descent, ops)
    }

    private class Engine(val metrics: MathMetrics) {

        // --- Rows: spacing and stretched delimiters --------------------------------

        fun row(kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            if (depth > MAX_DEPTH) throw Unsupported()
            if (kids.isEmpty()) return MathBox.EMPTY
            if (kids.size == 1) return node(kids[0], ctx, depth + 1)
            val boxes = arrayOfNulls<MathBox>(kids.size)
            var up = 0f
            var down = 0f
            var sized = false
            for (i in kids.indices) {
                if (isStretchyVertical(kids[i])) continue
                val b = node(kids[i], ctx, depth + 1)
                boxes[i] = b
                up = max(up, b.ascent - ctx.axis)
                down = max(down, b.descent + ctx.axis)
                sized = true
            }
            val target = if (sized) 2f * max(up, down) else 0f
            for (i in kids.indices) {
                if (boxes[i] == null) boxes[i] = fence(kids[i], styled(kids[i], ctx), target)
            }
            val cls = Array(kids.size) { classOf(kids[it]) }
            var prev = -1
            for (i in kids.indices) {
                val c = cls[i] ?: continue
                val p = if (prev >= 0) cls[prev] else null
                if (c == Cls.BIN && (p == null || p in BIN_BECOMES_ORD_AFTER)) cls[i] = Cls.ORD
                if ((c == Cls.REL || c == Cls.CLOSE || c == Cls.PUNCT) && p == Cls.BIN) cls[prev] = Cls.ORD
                prev = i
            }
            if (prev >= 0 && cls[prev] == Cls.BIN) cls[prev] = Cls.ORD
            val out = HBuilder()
            var last = -1
            for (i in kids.indices) {
                if (isApply(kids[i])) {
                    val before = if (last >= 0) cls[last] else null
                    val after = (i + 1 until kids.size).firstNotNullOfOrNull { cls[it] }
                    if (before != null && before != Cls.OP && after != Cls.OPEN) out.space(THIN * ctx.size)
                    continue
                }
                val c = cls[i]
                if (c != null && last >= 0) out.space(gap(kids[last], cls[last]!!, kids[i], c, ctx))
                out.add(boxes[i]!!)
                if (c != null) last = i
            }
            return out.build()
        }

        private fun gap(left: Element, lc: Cls, right: Element, rc: Cls, ctx: Ctx): Float {
            val r = left.attrs["rspace"]?.let { length(it, ctx) }
            val l = right.attrs["lspace"]?.let { length(it, ctx) }
            if (r != null || l != null) return (r ?: 0f) + (l ?: 0f)
            val code = SPACING[lc.ordinal * 8 + rc.ordinal]
            val mu = ctx.size / 18f
            return when {
                code > 0 -> code * mu
                code < 0 && ctx.level == 0 -> -code * mu
                else -> 0f
            }
        }

        private fun classOf(el: Element): Cls? {
            el.attrs["data-mjx-texclass"]?.let { tex ->
                return when (tex) {
                    "NONE" -> null
                    "OP" -> Cls.OP
                    "BIN" -> Cls.BIN
                    "REL" -> Cls.REL
                    "OPEN" -> Cls.OPEN
                    "CLOSE" -> Cls.CLOSE
                    "PUNCT" -> Cls.PUNCT
                    "INNER" -> Cls.INNER
                    else -> Cls.ORD
                }
            }
            val kids = el.elementChildren()
            return when (el.name) {
                "mspace", "none", "mprescripts" -> null
                "mo" -> opClass(tokenText(el).trim())
                "mtext" -> if (tokenText(el).isBlank()) null else Cls.ORD
                in SCRIPTED -> kids.firstOrNull()?.let { classOf(it) } ?: Cls.ORD
                "mstyle", "mpadded", "mphantom" -> if (kids.size == 1) classOf(kids[0]) else Cls.ORD
                else -> Cls.ORD
            }
        }

        private fun opClass(t: String): Cls? = when {
            t.isEmpty() || t in INVISIBLE -> null
            t in LARGE_OPS || t in MOVABLE -> Cls.OP
            t in RELATIONS -> Cls.REL
            t in BINARIES -> Cls.BIN
            t in OPEN_FENCES -> Cls.OPEN
            t in CLOSE_FENCES -> Cls.CLOSE
            t == "," || t == ";" -> Cls.PUNCT
            else -> Cls.ORD
        }

        private fun isApply(el: Element): Boolean = el.name == "mo" && tokenText(el).trim() == APPLY

        private fun isStretchyVertical(el: Element): Boolean {
            if (el.name != "mo") return false
            val s = el.attrs["stretchy"]
            if (s == "false") return false
            val t = tokenText(el).trim()
            if (t.isEmpty() || t !in VERTICAL_STRETCHY) return false
            return s == "true" || el.attrs["minsize"] != null || t in FENCES
        }

        /** A vertical delimiter [target] px tall (or its set size), centered on the axis. */
        fun fence(el: Element, ctx: Ctx, target: Float): MathBox {
            val ch = tokenText(el).trim()
            if (ch.isEmpty()) return MathBox.EMPTY
            val s = ctx.size
            val natural = glyph(ch, s, italic = false, bold = false, ctx = ctx)
            var total = target
            length(el.attrs["minsize"], ctx, s)?.let { total = max(total, it) }
            el.attrs["maxsize"]?.takeIf { it.trim() != "infinity" }?.let { raw ->
                length(raw, ctx, s)?.let { total = min(total, it) }
            }
            if (total <= natural.height * 1.12f) return if (ch in BARS) bar(ch, ctx) else natural
            val w = Shapes.delimiterWidth(ch, total, s)
            val pad = 0.1f * s
            val top = -(ctx.axis + total / 2f)
            val lines = Shapes.delimiter(ch, pad, top, w, total)
                ?: return centered(glyph(ch, s * total / max(natural.height, 1f), false, false, ctx), ctx)
            val sw = max(1f, (0.055f * s + 0.012f * total).coerceAtMost(0.09f * s))
            return MathBox(w + 2f * pad, -top, top + total, lines.map { MathOp.Stroke(it, sw, ctx.muted) })
        }

        fun centered(b: MathBox, ctx: Ctx): MathBox {
            val dy = -ctx.axis - (b.descent - b.ascent) / 2f
            return MathBox(b.width, b.ascent - dy, b.descent + dy, b.moved(0f, dy))
        }

        // --- Elements --------------------------------------------------------------

        fun node(el: Element, outer: Ctx, depth: Int): MathBox {
            if (depth > MAX_DEPTH || !supported(el)) throw Unsupported()
            val ctx = styled(el, outer)
            val kids = el.elementChildren()
            return when (el.name) {
                "semantics", "maction" -> kids.firstOrNull()?.let { node(it, ctx, depth + 1) } ?: MathBox.EMPTY
                "annotation", "annotation-xml", "none", "mprescripts" -> MathBox.EMPTY
                "mi", "mn", "mtext", "ms" -> token(el, ctx)
                "mo" -> operator(el, ctx)
                "mspace" -> MathBox(
                    length(el.attrs["width"], ctx) ?: 0f,
                    length(el.attrs["height"], ctx) ?: 0f,
                    length(el.attrs["depth"], ctx) ?: 0f,
                    emptyList(),
                )
                "mphantom" -> row(kids, ctx, depth).let { MathBox(it.width, it.ascent, it.descent, emptyList()) }
                "mpadded" -> padded(el, kids, ctx, depth)
                "msub" -> scripted(kids, ctx, depth, subAt = 1, supAt = 0)
                "msup" -> scripted(kids, ctx, depth, subAt = 0, supAt = 1)
                "msubsup" -> scripted(kids, ctx, depth, subAt = 1, supAt = 2)
                "munder", "mover", "munderover" -> underOver(el, kids, ctx, depth)
                "mmultiscripts" -> multiscripts(kids, ctx, depth)
                "mfrac" -> fraction(el, kids, ctx, depth)
                "msqrt" -> radical(row(kids, ctx, depth), null, ctx)
                "mroot" -> {
                    if (kids.size != 2) throw Unsupported()
                    radical(node(kids[0], ctx, depth + 1), node(kids[1], ctx.script(2), depth + 1), ctx)
                }
                "mtable" -> table(el, ctx, depth)
                "menclose" -> enclose(el, kids, ctx, depth)
                "mfenced" -> fenced(el, kids, ctx, depth)
                else -> row(kids, ctx, depth) // math, mrow, mstyle, mtr, mtd, mlabeledtr outside a table
            }
        }

        private fun styled(el: Element, ctx: Ctx): Ctx {
            var c = ctx
            if (el.name == "mstyle") {
                el.attrs["displaystyle"]?.let { c = c.copy(display = it.trim() == "true") }
                el.attrs["scriptlevel"]?.trim()?.let { s ->
                    val n = s.removePrefix("+").toIntOrNull()
                    if (n != null) {
                        val relative = s.startsWith("+") || s.startsWith("-")
                        c = c.copy(level = max(0, if (relative) c.level + n else n))
                    }
                }
                el.attrs["mathvariant"]?.let { c = c.copy(variant = it.trim()) }
            }
            (el.attrs["mathcolor"] ?: el.attrs["color"])?.let { if (!isPlainColor(it)) c = c.copy(muted = true) }
            el.attrs["mathsize"]?.let { raw -> sizeFactor(raw, c)?.let { c = c.copy(scale = c.scale * it) } }
            return c
        }

        private fun isPlainColor(raw: String): Boolean =
            raw.trim().lowercase() in setOf("black", "#000", "#000000", "currentcolor", "inherit", "initial", "")

        private fun sizeFactor(raw: String, ctx: Ctx): Float? = when (val r = raw.trim().lowercase()) {
            "small" -> 0.85f
            "normal" -> 1f
            "big" -> 1.2f
            else -> length(r, ctx, ctx.size)?.let { it / ctx.size }?.takeIf { it > 0f }
        }

        private fun token(el: Element, ctx: Ctx): MathBox {
            val raw = tokenText(el)
            val text = when (el.name) {
                "mtext" -> raw.replace(NBSP, ' ')
                "ms" -> (el.attrs["lquote"] ?: "\"") + raw + (el.attrs["rquote"] ?: "\"")
                else -> raw.trim()
            }
            if (text.isEmpty()) return MathBox.EMPTY
            val variant = el.attrs["mathvariant"]?.trim() ?: ctx.variant
            val italic = el.name == "mi" && text.codePointCount(0, text.length) == 1 &&
                el.attrs["data-mjx-variant"] == null && !isStyledLetter(text.codePointAt(0))
            return styledText(text, variant, italic, ctx.size, ctx)
        }

        private fun operator(el: Element, ctx: Ctx): MathBox {
            val t = tokenText(el).trim()
            if (t.isEmpty() || t in INVISIBLE) return MathBox.EMPTY
            val large = el.attrs["largeop"] == "true" || (t in LARGE_OPS && el.attrs["largeop"] != "false")
            if (large) return largeOp(t, ctx)
            if (el.attrs["minsize"] != null && isStretchyVertical(el)) return fence(el, ctx, 0f)
            if (t in BARS) return bar(t, ctx)
            return styledText(t, el.attrs["mathvariant"]?.trim() ?: ctx.variant, false, ctx.size, ctx)
        }

        /** A vertical bar trimmed to its ink plus TeX's narrow side bearings; text fonts set it wide. */
        fun bar(t: String, ctx: Ctx): MathBox {
            val m = metrics.measure(t, ctx.size, false, false)
            val side = 0.1f * ctx.size
            val ink = (m.inkRight - m.inkLeft).coerceAtLeast(0f)
            val op = MathOp.Glyph(t, side - m.inkLeft, 0f, ctx.size, false, false, ctx.muted)
            return MathBox(ink + 2f * side, m.ascent, m.descent, listOf(op))
        }

        /** Sums and integrals: larger in display style, always centered on the axis. */
        private fun largeOp(t: String, ctx: Ctx): MathBox {
            val integral = t in INTEGRALS
            val f = when {
                ctx.display && integral -> 1.8f
                ctx.display -> 1.45f
                integral -> 1.25f
                else -> 1.1f
            }
            return centered(glyph(t, ctx.size * f, italic = false, bold = false, ctx = ctx), ctx)
        }

        private fun styledText(text: String, variant: String?, defaultItalic: Boolean, size: Float, ctx: Ctx): MathBox {
            var t = text
            var italic = defaultItalic && variant == null
            var bold = false
            if (variant != null) {
                italic = "italic" in variant
                bold = "bold" in variant
                val mapped = Alphabets.map(t, variant)
                if (mapped != null && metrics.canDraw(mapped)) {
                    t = mapped
                    italic = false
                    bold = false
                }
            }
            if (!metrics.canDraw(t)) {
                Alphabets.plain(t)?.let { (plain, b, i) ->
                    t = plain
                    bold = bold || b
                    italic = italic || i
                }
            }
            return glyph(t, size, italic, bold, ctx)
        }

        fun glyph(text: String, size: Float, italic: Boolean, bold: Boolean, ctx: Ctx): MathBox {
            val m = metrics.measure(text, size, italic, bold)
            return MathBox(m.width, m.ascent, m.descent, listOf(MathOp.Glyph(text, 0f, 0f, size, italic, bold, ctx.muted)))
        }

        private fun padded(el: Element, kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            val inner = row(kids, ctx, depth)
            val pseudo = mapOf("width" to inner.width, "height" to inner.ascent, "depth" to inner.descent)
            fun dim(attr: String, cur: Float): Float {
                val raw = el.attrs[attr]?.trim()?.takeIf { it.isNotEmpty() } ?: return cur
                val relative = raw[0] == '+' || raw[0] == '-'
                val v = length(if (relative) raw.substring(1) else raw, ctx, cur, pseudo) ?: return cur
                return when {
                    !relative -> v
                    raw[0] == '+' -> cur + v
                    else -> cur - v
                }
            }
            val lspace = dim("lspace", 0f)
            val voffset = dim("voffset", 0f)
            return MathBox(
                dim("width", inner.width),
                dim("height", inner.ascent),
                dim("depth", inner.descent),
                inner.moved(lspace, -voffset),
            )
        }

        /** A length attribute in px; unitless and % values are relative to [ref]. */
        fun length(raw: String?, ctx: Ctx, ref: Float = 0f, pseudo: Map<String, Float> = emptyMap()): Float? {
            val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            NAMED_SPACES[s]?.let { return it * ctx.size / 18f }
            val m = LENGTH.matchEntire(s) ?: return null
            val n = m.groupValues[2].toFloatOrNull() ?: return null
            val sign = if (m.groupValues[1] == "-") -1f else 1f
            val em = ctx.size
            val v = when (val unit = m.groupValues[3]) {
                "em" -> n * em
                "ex" -> n * XH * em
                "pt" -> n * em / 10f
                "px" -> n * em / 16f
                "mu" -> n * em / 18f
                "pc" -> n * 1.2f * em
                "in" -> n * 7.227f * em
                "cm" -> n * 2.845f * em
                "mm" -> n * 0.2845f * em
                "%" -> n / 100f * ref
                "" -> n * ref
                else -> pseudo[unit]?.let { n * it } ?: return null
            }
            return sign * v
        }

        // --- Scripts and limits ----------------------------------------------------

        private fun scripted(kids: List<Element>, ctx: Ctx, depth: Int, subAt: Int, supAt: Int): MathBox {
            val baseEl = kids.getOrNull(0) ?: return MathBox.EMPTY
            val base = node(baseEl, ctx, depth + 1)
            val sub = if (subAt > 0) kids.getOrNull(subAt)?.let { node(it, ctx.script(), depth + 1) } else null
            val sup = if (supAt > 0) kids.getOrNull(supAt)?.let { node(it, ctx.script(), depth + 1) } else null
            return attach(base, baseEl, sub, sup, ctx)
        }

        private fun attach(base: MathBox, baseEl: Element, sub: MathBox?, sup: MathBox?, ctx: Ctx): MathBox {
            val s = ctx.size
            val (u, v) = shifts(base, baseEl, sup?.descent, sub?.ascent, ctx)
            val integral = isIntegral(baseEl)
            val supX = base.width + when {
                integral -> 0.08f * s
                isItalicLetter(baseEl) -> 0.04f * s
                else -> 0f
            }
            val subX = if (integral) base.width - 0.45f * base.width / integralCount(baseEl) else base.width
            val out = HBuilder()
            out.place(base, 0f, 0f)
            var right = base.width
            if (sup != null) {
                out.place(sup, supX, -u)
                right = max(right, supX + sup.width)
            }
            if (sub != null) {
                out.place(sub, subX, v)
                right = max(right, subX + sub.width)
            }
            return out.build(right + SCRIPT_SPACE * s)
        }

        /** TeX's rule 18: how far a superscript rises ([first]) and a subscript drops ([second]). */
        private fun shifts(base: MathBox, baseEl: Element?, supDescent: Float?, subAscent: Float?, ctx: Ctx): Pair<Float, Float> {
            val s = ctx.size
            val ss = ctx.script().size
            val t = ctx.rule
            val char = baseEl != null && isCharBox(baseEl)
            var u = if (char) 0f else base.ascent - 0.386f * ss
            var v = if (char) 0f else base.descent + 0.05f * ss
            if (supDescent != null) {
                u = maxOf(u, (if (ctx.display) 0.413f else 0.363f) * s, supDescent + XH * s / 4f)
            }
            if (subAscent != null) {
                v = if (supDescent == null) maxOf(v, 0.15f * s, subAscent - 0.8f * XH * s) else max(v, 0.247f * s)
            }
            if (supDescent != null && subAscent != null) {
                val gap = (u - supDescent) - (subAscent - v)
                if (gap < 4f * t) {
                    v += 4f * t - gap
                    val psi = 0.8f * XH * s - (u - supDescent)
                    if (psi > 0f) {
                        u += psi
                        v -= psi
                    }
                }
            }
            return u to v
        }

        private fun multiscripts(kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            val baseEl = kids.firstOrNull() ?: return MathBox.EMPTY
            val base = node(baseEl, ctx, depth + 1)
            val post = ArrayList<Pair<MathBox?, MathBox?>>()
            val pre = ArrayList<Pair<MathBox?, MathBox?>>()
            var into = post
            var i = 1
            while (i < kids.size) {
                val k = kids[i]
                if (k.name == "mprescripts") {
                    into = pre
                    i++
                    continue
                }
                val supEl = kids.getOrNull(i + 1)?.takeIf { it.name != "mprescripts" }
                val sub = k.takeIf { it.name != "none" }?.let { node(it, ctx.script(), depth + 1) }
                val sup = supEl?.takeIf { it.name != "none" }?.let { node(it, ctx.script(), depth + 1) }
                into.add(sub to sup)
                i += if (supEl != null) 2 else 1
            }
            val all = post + pre
            val supD = all.mapNotNull { it.second?.descent }.maxOrNull()
            val subA = all.mapNotNull { it.first?.ascent }.maxOrNull()
            val (u, v) = shifts(base, baseEl, supD, subA, ctx)
            val gap = SCRIPT_SPACE * ctx.size
            val out = HBuilder()
            for ((sub, sup) in pre) {
                val w = max(sub?.width ?: 0f, sup?.width ?: 0f)
                sup?.let { out.place(it, out.x + w - it.width, -u) }
                sub?.let { out.place(it, out.x + w - it.width, v) }
                out.space(w + gap)
            }
            out.add(base)
            for ((sub, sup) in post) {
                val w = max(sub?.width ?: 0f, sup?.width ?: 0f)
                sup?.let { out.place(it, out.x, -u) }
                sub?.let { out.place(it, out.x, v) }
                out.space(w + gap)
            }
            return out.build()
        }

        private fun underOver(el: Element, kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            val baseEl = kids.getOrNull(0) ?: return MathBox.EMPTY
            val underEl = if (el.name == "mover") null else kids.getOrNull(1)
            val overEl = when (el.name) {
                "mover" -> kids.getOrNull(1)
                "munderover" -> kids.getOrNull(2)
                else -> null
            }
            val mo = unwrapMo(baseEl)
            if (mo != null && movable(mo) && !ctx.display) {
                val base = node(baseEl, ctx, depth + 1)
                val sub = underEl?.let { node(it, ctx.script(), depth + 1) }
                val sup = overEl?.let { node(it, ctx.script(), depth + 1) }
                return attach(base, baseEl, sub, sup, ctx)
            }
            val overAccent = overEl != null && isAccent(el.attrs["accent"], overEl)
            val underAccent = underEl != null && isAccent(el.attrs["accentunder"], underEl)
            val over = if (overEl != null && !overAccent) node(overEl, ctx.script(), depth + 1) else null
            val under = if (underEl != null && !underAccent) node(underEl, ctx.script(), depth + 1) else null
            val arrow = mo?.takeIf { it.attrs["stretchy"] != "false" }?.let { tokenText(it).trim() }
                ?.takeIf { it in HORIZONTAL_ARROWS }
            var base = if (arrow != null && (over != null || under != null)) {
                val labels = max(over?.width ?: 0f, under?.width ?: 0f)
                stretchedArrow(arrow, labels + 0.6f * ctx.size, styled(mo!!, ctx))
            } else {
                node(baseEl, ctx, depth + 1)
            }
            if (overAccent) base = accentOver(base, baseEl, overEl!!, ctx, depth)
            if (underAccent) base = accentUnder(base, underEl!!, ctx, depth)
            if (over == null && under == null) return base
            return limits(base, over, under, ctx)
        }

        private fun isAccent(attr: String?, mark: Element): Boolean =
            attr == "true" || (attr == null && operatorText(mark)?.let { it in ACCENT_MARKS } == true)

        private fun stretchedArrow(ch: String, minWidth: Float, ctx: Ctx): MathBox {
            val natural = glyph(ch, ctx.size, italic = false, bold = false, ctx = ctx)
            val w = max(minWidth, natural.width)
            val h = (if (ch == "⇌") 0.5f else 0.36f) * ctx.size
            val top = -ctx.axis - h / 2f
            val lines = Shapes.horizontal(ch, 0f, top, w, h) ?: return natural
            return MathBox(w, -top, top + h, lines.map { MathOp.Stroke(it, ctx.rule, ctx.muted) })
        }

        /** TeX's rule 13a: limits stacked over and under a centered base. */
        private fun limits(base: MathBox, over: MathBox?, under: MathBox?, ctx: Ctx): MathBox {
            val s = ctx.size
            val w = maxOf(base.width, over?.width ?: 0f, under?.width ?: 0f)
            val out = HBuilder()
            out.place(base, (w - base.width) / 2f, 0f)
            if (over != null) {
                val y = -(base.ascent + max(0.111f * s, 0.2f * s - over.descent) + over.descent)
                out.place(over, (w - over.width) / 2f, y)
                out.ascent = max(out.ascent, -y + over.ascent + 0.1f * s)
            }
            if (under != null) {
                val y = base.descent + max(0.167f * s, 0.6f * s - under.ascent) + under.ascent
                out.place(under, (w - under.width) / 2f, y)
                out.descent = max(out.descent, y + under.descent + 0.1f * s)
            }
            return out.build(w)
        }

        // --- Accents, bars and braces ----------------------------------------------

        private fun accentOver(base: MathBox, baseEl: Element, markEl: Element, ctx: Ctx, depth: Int): MathBox {
            val s = ctx.size
            val t = ctx.rule
            val mark = operatorText(markEl) ?: return limits(base, node(markEl, ctx, depth + 1), null, ctx)
            val muted = styled(markEl, ctx).muted
            val stretchy = unwrapMo(markEl)?.attrs?.get("stretchy") != "false"
            val wide = !isSingleToken(baseEl)
            val out = HBuilder()
            out.place(base, 0f, 0f)
            when {
                mark in LINE_MARKS -> {
                    out.rule(0f, -(base.ascent + 4f * t), base.width, t, muted)
                    out.ascent += t
                }
                mark in OVER_BRACES || (wide && stretchy && Shapes.isHorizontal(mark)) -> {
                    val h = markHeight(mark, base.width, s)
                    val top = -(base.ascent + 0.1f * s + h)
                    val lines = Shapes.horizontal(mark, 0f, top, base.width, h)
                        ?: return glyphAccent(base, baseEl, mark, muted, ctx, over = true)
                    for (l in lines) out.stroke(l, t, muted)
                    out.ascent += 0.05f * s
                }
                else -> return glyphAccent(base, baseEl, mark, muted, ctx, over = true)
            }
            return out.build(base.width)
        }

        private fun accentUnder(base: MathBox, markEl: Element, ctx: Ctx, depth: Int): MathBox {
            val s = ctx.size
            val t = ctx.rule
            val mark = operatorText(markEl) ?: return limits(base, null, node(markEl, ctx, depth + 1), ctx)
            val muted = styled(markEl, ctx).muted
            val out = HBuilder()
            out.place(base, 0f, 0f)
            when {
                mark in LINE_MARKS -> {
                    out.rule(0f, base.descent + 3f * t, base.width, t, muted)
                    out.descent += t
                }
                mark in UNDER_BRACES || Shapes.isHorizontal(mark) -> {
                    val h = markHeight(mark, base.width, s)
                    val top = base.descent + 0.1f * s
                    val lines = Shapes.horizontal(mark, 0f, top, base.width, h)
                        ?: return glyphAccent(base, markEl, mark, muted, ctx, over = false)
                    for (l in lines) out.stroke(l, t, muted)
                    out.descent += 0.05f * s
                }
                else -> return glyphAccent(base, markEl, mark, muted, ctx, over = false)
            }
            return out.build(base.width)
        }

        /** A font accent (hat, dot, tilde, small arrow) centered just clear of the base's ink. */
        private fun glyphAccent(base: MathBox, baseEl: Element, mark: String, muted: Boolean, ctx: Ctx, over: Boolean): MathBox {
            val s = ctx.size
            val shown = SPACING_ACCENT[mark] ?: mark
            val g = glyph(shown, if (mark in ARROW_ACCENTS) 0.75f * s else s, false, false, ctx.copy(muted = muted))
            val skew = if (over && isItalicLetter(baseEl)) 0.06f * s else 0f
            val x = (base.width - g.width) / 2f + skew
            val y = if (over) -(base.ascent + 0.06f * s) - g.descent else base.descent + 0.06f * s + g.ascent
            val out = HBuilder()
            out.place(base, 0f, 0f)
            out.place(g, x, y)
            return out.build(base.width)
        }

        private fun markHeight(mark: String, width: Float, s: Float): Float = when (mark) {
            in OVER_BRACES, in UNDER_BRACES -> (0.25f * s + 0.03f * width).coerceAtMost(0.5f * s)
            in HORIZONTAL_ARROWS -> 0.3f * s
            "~", "˜", TILDE -> 0.2f * s
            else -> (0.15f * s + 0.05f * width).coerceAtMost(0.35f * s)
        }

        // --- Fractions and radicals ------------------------------------------------

        private fun fraction(el: Element, kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            if (kids.size != 2) throw Unsupported()
            val inner = if (ctx.display) ctx.copy(display = false) else ctx.script()
            val num = node(kids[0], inner, depth + 1)
            val den = node(kids[1], inner, depth + 1)
            val s = ctx.size
            val axis = ctx.axis
            val th = thickness(el.attrs["linethickness"], ctx)
            if (el.attrs["bevelled"] == "true") {
                val out = HBuilder()
                out.place(num, 0f, -0.3f * s)
                out.space(num.width)
                out.add(glyph("/", s * 1.2f, false, false, ctx))
                out.place(den, out.x, 0.15f * s)
                out.space(den.width)
                return out.build()
            }
            var u = if (ctx.display) 0.677f * s else if (th > 0f) 0.394f * s else 0.444f * s
            var v = if (ctx.display) 0.686f * s else 0.345f * s
            if (th > 0f) {
                val phi = if (ctx.display) 3f * th else th
                val numGap = (u - num.descent) - (axis + th / 2f)
                if (numGap < phi) u += phi - numGap
                val denGap = (axis - th / 2f) - (den.ascent - v)
                if (denGap < phi) v += phi - denGap
            } else {
                val phi = (if (ctx.display) 0.28f else 0.12f) * s
                val clear = (u - num.descent) - (den.ascent - v)
                if (clear < phi) {
                    u += (phi - clear) / 2f
                    v += (phi - clear) / 2f
                }
            }
            val pad = 0.12f * s
            val w = max(num.width, den.width) + 2f * pad
            fun x(align: String?, bw: Float) = when (align) {
                "left" -> pad
                "right" -> w - pad - bw
                else -> (w - bw) / 2f
            }
            val out = HBuilder()
            out.place(num, x(el.attrs["numalign"], num.width), -u)
            out.place(den, x(el.attrs["denomalign"], den.width), v)
            if (th > 0f) out.rule(pad / 2f, -(axis + th / 2f), w - pad, th, ctx.muted)
            return out.build(w)
        }

        private fun thickness(raw: String?, ctx: Ctx): Float {
            val t = ctx.rule
            val r = raw?.trim()?.lowercase() ?: return t
            return when (r) {
                "thin" -> t / 2f
                "medium" -> t
                "thick" -> 2f * t
                else -> length(r, ctx, ref = t) ?: t
            }.coerceAtLeast(0f)
        }

        private fun radical(content: MathBox, index: MathBox?, ctx: Ctx): MathBox {
            val s = ctx.size
            val t = ctx.rule
            val clearance = t + (if (ctx.display) 0.11f else 0.06f) * s
            val barTop = -(content.ascent + clearance + t)
            val bottom = max(content.descent, 0.1f * s) + 0.06f * s
            val h = bottom - barTop
            val signW = (0.45f * s + 0.08f * (h - s)).coerceIn(0.45f * s, 0.8f * s)
            var shift = 0f
            var indexY = 0f
            if (index != null) {
                indexY = bottom - 0.6f * h - index.descent
                shift = max(0f, index.width - 0.55f * signW)
            }
            val out = HBuilder()
            if (index != null) out.place(index, shift + 0.55f * signW - index.width, indexY)
            out.stroke(Shapes.radical(shift, barTop + t / 2f, signW, bottom), t * 1.15f, ctx.muted)
            val barX = shift + signW
            val barW = content.width + 0.1f * s
            out.rule(barX, barTop, barW, t, ctx.muted)
            out.place(content, barX + 0.04f * s, 0f)
            out.ascent = max(out.ascent, -barTop + t)
            return out.build(barX + barW + 0.04f * s)
        }

        // --- Tables: matrices, cases, aligned systems --------------------------------

        private class Cell(val box: MathBox, val align: Char)

        private fun table(el: Element, ctx: Ctx, depth: Int): MathBox {
            val s = ctx.size
            val cellCtx = ctx.copy(display = el.attrs["displaystyle"] == "true")
            val small = "mwe-math-smallmatrix" in el.classes
            val rowEls = el.elementChildren().filter { it.name == "mtr" || it.name == "mlabeledtr" }
            if (rowEls.isEmpty()) return MathBox.EMPTY
            val tableAlign = el.attrs["columnalign"]?.trim()?.split(WS)
            val classAlign = el.classes.firstOrNull { it.startsWith(ALIGN_CLASS) }?.removePrefix(ALIGN_CLASS)
            val grid = ArrayList<List<Cell>>()
            val labels = ArrayList<MathBox?>()
            val extra = FloatArray(rowEls.size)
            for ((i, r) in rowEls.withIndex()) {
                val rctx = styled(r, cellCtx)
                var cells = r.elementChildren()
                if (r.name == "mlabeledtr" && cells.isNotEmpty()) {
                    labels.add(row(cells[0].elementChildren(), styled(cells[0], rctx), depth + 2))
                    cells = cells.drop(1)
                } else {
                    labels.add(null)
                }
                val rowAlign = r.attrs["columnalign"]?.trim()?.split(WS)
                grid.add(cells.mapIndexed { j, c ->
                    if (!supported(c)) throw Unsupported()
                    val cctx = styled(c, rctx)
                    val box = if (c.name == "mtd") row(c.elementChildren(), cctx, depth + 2) else node(c, rctx, depth + 2)
                    c.attrs["style"]?.let { st ->
                        PADDING_BOTTOM.find(st)?.let { m -> length(m.groupValues[1], cctx)?.let { extra[i] = max(extra[i], it) } }
                    }
                    Cell(box, alignOf(c, j, rowAlign, tableAlign, classAlign))
                })
            }
            val nCols = grid.maxOf { it.size }
            val colW = FloatArray(nCols)
            for (r in grid) for ((j, c) in r.withIndex()) colW[j] = max(colW[j], c.box.width)
            val colSpacing = spacingList(el, "columnspacing", SPACING_CLASS, ctx)
            val defaultColGap = (if (small) 0.333f else 1f) * s
            val colX = FloatArray(nCols)
            var x = 0f
            var filled = false
            for (j in 0 until nCols) {
                if (filled && colW[j] > 0f) x += colSpacing?.let { it[(j - 1) % it.size] } ?: defaultColGap
                colX[j] = x
                x += colW[j]
                if (colW[j] > 0f) filled = true
            }
            val tableW = x
            val strutA = (if (small) 0.55f else 0.75f) * s
            val strutD = (if (small) 0.2f else 0.3f) * s
            val rowGaps = spacingList(el, "rowspacing", null, ctx)
            val defaultRowGap = (if (small) 0.1f else if (cellCtx.display) 0.3f else 0.15f) * s
            val n = grid.size
            val rowA = FloatArray(n) { i -> max(strutA, max(grid[i].maxOfOrNull { it.box.ascent } ?: 0f, labels[i]?.ascent ?: 0f)) }
            val rowD = FloatArray(n) { i -> max(strutD, max(grid[i].maxOfOrNull { it.box.descent } ?: 0f, labels[i]?.descent ?: 0f)) }
            fun rowGap(i: Int) = (rowGaps?.let { it[min(i, it.lastIndex)] } ?: defaultRowGap) + extra[i]
            val frame = el.attrs["frame"]?.trim()?.let { it == "solid" || it == "dashed" } == true
            val padH = if (frame) 0.4f * s else 0f
            val padV = if (frame) 0.25f * s else 0f
            var total = 2f * padV
            for (i in 0 until n) total += rowA[i] + rowD[i] + if (i < n - 1) rowGap(i) else 0f
            val top = -(ctx.axis + total / 2f)
            val out = HBuilder()
            val labelX = padH * 2f + tableW + s
            var y = top + padV
            val rowLines = el.attrs["rowlines"]?.trim()?.split(WS)
            for (i in 0 until n) {
                val baseline = y + rowA[i]
                for ((j, c) in grid[i].withIndex()) {
                    val dx = when (c.align) {
                        'l' -> 0f
                        'r' -> colW[j] - c.box.width
                        else -> (colW[j] - c.box.width) / 2f
                    }
                    out.place(c.box, padH + colX[j] + dx, baseline)
                }
                labels[i]?.let { out.place(it, labelX, baseline) }
                y += rowA[i] + rowD[i]
                if (i < n - 1) {
                    val g = rowGap(i)
                    if (rowLines?.let { lineOn(it, i) } == true) out.rule(0f, y + g / 2f - ctx.rule / 2f, tableW + 2f * padH, ctx.rule, ctx.muted)
                    y += g
                }
            }
            val colLines = el.attrs["columnlines"]?.trim()?.split(WS)
            if (colLines != null) {
                for (j in 1 until nCols) {
                    if (!lineOn(colLines, j - 1)) continue
                    val mid = padH + (colX[j - 1] + colW[j - 1] + colX[j]) / 2f
                    out.rule(mid - ctx.rule / 2f, top, ctx.rule, total, ctx.muted)
                }
            }
            if (frame) {
                val w = tableW + 2f * padH
                val t = ctx.rule
                out.rule(0f, top, w, t, ctx.muted)
                out.rule(0f, top + total - t, w, t, ctx.muted)
                out.rule(0f, top, t, total, ctx.muted)
                out.rule(w - t, top, t, total, ctx.muted)
            }
            out.ascent = max(out.ascent, -top)
            out.descent = max(out.descent, top + total)
            val width = if (labels.any { it != null }) labelX + labels.maxOf { it?.width ?: 0f } else tableW + 2f * padH
            return out.build(width)
        }

        private fun lineOn(list: List<String>, i: Int): Boolean = list[min(i, list.lastIndex)].let { it == "solid" || it == "dashed" }

        private fun alignOf(cell: Element, j: Int, rowAlign: List<String>?, tableAlign: List<String>?, classAlign: String?): Char {
            cell.classes.firstOrNull { it.startsWith(ALIGN_CLASS) }?.let { return letter(it.last()) }
            cell.attrs["columnalign"]?.let { return word(it.trim()) }
            rowAlign?.let { return word(it[min(j, it.lastIndex)]) }
            tableAlign?.let { return word(it[min(j, it.lastIndex)]) }
            classAlign?.takeIf { it.isNotEmpty() }?.let { return letter(it[j % it.length]) }
            return 'c'
        }

        private fun letter(c: Char): Char = if (c == 'l' || c == 'r') c else 'c'

        private fun word(w: String): Char = when (w) {
            "left" -> 'l'
            "right" -> 'r'
            else -> 'c'
        }

        /** Spacing from an attribute (last value repeats) or a MediaWiki class (values cycle). */
        private fun spacingList(el: Element, attr: String, classPrefix: String?, ctx: Ctx): List<Float>? {
            el.attrs[attr]?.trim()?.split(WS)?.mapNotNull { length(it, ctx) }?.takeIf { it.isNotEmpty() }?.let { values ->
                // An attribute's last value repeats; padding the list makes the cyclic lookup do the same.
                return values + List(MAX_COLUMNS) { values.last() }
            }
            if (classPrefix == null) return null
            val cls = el.classes.firstOrNull { it.startsWith(classPrefix) } ?: return null
            return cls.removePrefix(classPrefix).split('-').mapNotNull { length(it, ctx) }.takeIf { it.isNotEmpty() }
        }

        // --- Enclosures and fences ---------------------------------------------------

        private fun enclose(el: Element, kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            val notes = notations(el)
            val content = row(kids, ctx, depth)
            if ("radical" in notes) return radical(content, null, ctx)
            val s = ctx.size
            val t = ctx.rule
            val framed = notes.any { it !in STRIKES }
            val p = if (framed) 0.2f * s else 0f
            val left = if ("longdiv" in notes) 0.45f * s else p
            val w = content.width + left + p
            val top = -(content.ascent + p)
            val bottom = content.descent + p
            val out = HBuilder()
            out.place(content, left, 0f)
            val m = ctx.muted
            for (n in notes) when (n) {
                "box", "roundedbox" -> {
                    out.rule(0f, top, w, t, m)
                    out.rule(0f, bottom - t, w, t, m)
                    out.rule(0f, top, t, bottom - top, m)
                    out.rule(w - t, top, t, bottom - top, m)
                }
                "circle" -> out.stroke(ellipse(w / 2f, (top + bottom) / 2f, w / 2f, (bottom - top) / 2f), t, m)
                "left" -> out.rule(0f, top, t, bottom - top, m)
                "right" -> out.rule(w - t, top, t, bottom - top, m)
                "top" -> out.rule(0f, top, w, t, m)
                "bottom" -> out.rule(0f, bottom - t, w, t, m)
                "actuarial" -> {
                    out.rule(0f, top, w, t, m)
                    out.rule(w - t, top, t, bottom - top, m)
                }
                "madruwb" -> {
                    out.rule(w - t, top, t, bottom - top, m)
                    out.rule(0f, bottom - t, w, t, m)
                }
                "longdiv" -> {
                    out.rule(0.2f * s, top, w - 0.2f * s, t, m)
                    Shapes.delimiter(")", 0f, top, 0.3f * s, bottom - top)?.forEach { out.stroke(it, t, m) }
                }
                "phasorangle" -> out.stroke(floatArrayOf(0.4f * s, top, 0f, bottom, w, bottom), t, m)
                "updiagonalstrike" -> out.stroke(floatArrayOf(0f, bottom, w, top), t, m)
                "downdiagonalstrike" -> out.stroke(floatArrayOf(0f, top, w, bottom), t, m)
                "verticalstrike" -> out.stroke(floatArrayOf(w / 2f, top, w / 2f, bottom), t, m)
                "horizontalstrike" -> out.stroke(floatArrayOf(0f, -ctx.axis, w, -ctx.axis), t, m)
                "updiagonalarrow", "northeastarrow" -> {
                    out.stroke(floatArrayOf(0f, bottom, w, top), t, m)
                    val hd = 0.25f * s
                    out.stroke(floatArrayOf(w - hd, top, w, top, w, top + hd), t, m)
                }
            }
            return out.build(w)
        }

        private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float): FloatArray {
            val n = 36
            return FloatArray((n + 1) * 2) { i ->
                val a = (i / 2) * (2.0 * Math.PI / n)
                if (i % 2 == 0) cx + rx * cos(a).toFloat() else cy + ry * sin(a).toFloat()
            }
        }

        /** The deprecated `<mfenced>`: rebuilt as a row of stretchy fences and separators. */
        private fun fenced(el: Element, kids: List<Element>, ctx: Ctx, depth: Int): MathBox {
            fun mo(text: String, cls: String) =
                Element("mo", mapOf("data-mjx-texclass" to cls, "stretchy" to "true"), listOf(TextNode(text)))
            val open = el.attrs["open"] ?: "("
            val close = el.attrs["close"] ?: ")"
            val seps = (el.attrs["separators"] ?: ",").filterNot { it.isWhitespace() }
            val items = ArrayList<Element>()
            if (open.isNotEmpty()) items.add(mo(open, "OPEN"))
            for ((i, k) in kids.withIndex()) {
                if (i > 0 && seps.isNotEmpty()) {
                    val sep = seps[min(i - 1, seps.length - 1)].toString()
                    items.add(Element("mo", mapOf("data-mjx-texclass" to "PUNCT"), listOf(TextNode(sep))))
                }
                items.add(k)
            }
            if (close.isNotEmpty()) items.add(mo(close, "CLOSE"))
            return row(items, ctx, depth)
        }
    }

    // --- Tree helpers ---------------------------------------------------------------

    private fun Element.elementChildren(): List<Element> = children.filterIsInstance<Element>()

    private fun tokenText(el: Element): String = buildString {
        val stack = ArrayDeque<HtmlNode>(el.children.reversed())
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is TextNode -> append(n.text)
                is Element -> n.children.reversed().forEach(stack::addLast)
            }
        }
    }

    /** [el] without single-child `mrow`/`mstyle`/`mpadded` wrappers. */
    private fun unwrap(el: Element): Element {
        var e = el
        while (e.name == "mrow" || e.name == "mstyle" || e.name == "mpadded") {
            val kids = e.elementChildren()
            if (kids.size != 1) return e
            e = kids[0]
        }
        return e
    }

    private fun unwrapMo(el: Element): Element? = unwrap(el).takeIf { it.name == "mo" }

    private fun operatorText(el: Element): String? = unwrapMo(el)?.let { tokenText(it).trim().ifEmpty { null } }

    private fun movable(mo: Element): Boolean = when (mo.attrs["movablelimits"]) {
        "true" -> true
        "false" -> false
        else -> tokenText(mo).trim() in MOVABLE
    }

    private fun isSingleToken(el: Element): Boolean {
        val u = unwrap(el)
        if (u.name !in TOKENS) return false
        val t = tokenText(u).trim()
        return t.isNotEmpty() && t.codePointCount(0, t.length) == 1
    }

    /** TeX's "character box": a lone glyph, whose scripts ignore its own height. */
    private fun isCharBox(el: Element): Boolean {
        val u = unwrap(el)
        return isSingleToken(u) && tokenText(u).trim() !in LARGE_OPS
    }

    private fun integralCount(el: Element): Int = when (operatorText(el)) {
        "∬", "∯" -> 2
        "∭", "∰" -> 3
        else -> 1
    }

    private fun isIntegral(el: Element): Boolean = unwrapMo(el)?.let { tokenText(it).trim() in INTEGRALS } == true

    private fun isItalicLetter(el: Element): Boolean {
        val u = unwrap(el)
        return u.name == "mi" && isSingleToken(u) && u.attrs["mathvariant"] == null && u.attrs["data-mjx-variant"] == null
    }

    private fun c(code: Int): String = Char(code).toString()

    /**
     * A letter whose style is its code point (math bold 𝐅, double-struck ℝ,
     * ℓ, ℏ): drawn as is, never slanted again — the fallback font has no
     * italic, so asking for one would only skew it.
     */
    internal fun isStyledLetter(cp: Int): Boolean = cp in 0x1D400..0x1D7FF || cp in 0x2100..0x214F

    // --- Unicode math alphabets ---------------------------------------------------------

    private object Alphabets {
        private val DOUBLE = mapOf('C' to 0x2102, 'H' to 0x210D, 'N' to 0x2115, 'P' to 0x2119, 'Q' to 0x211A, 'R' to 0x211D, 'Z' to 0x2124)
        private val SCRIPT = mapOf(
            'B' to 0x212C, 'E' to 0x2130, 'F' to 0x2131, 'H' to 0x210B, 'I' to 0x2110, 'L' to 0x2112,
            'M' to 0x2133, 'R' to 0x211B, 'e' to 0x212F, 'g' to 0x210A, 'o' to 0x2134,
        )
        private val FRAKTUR = mapOf('C' to 0x212D, 'H' to 0x210C, 'I' to 0x2111, 'R' to 0x211C, 'Z' to 0x2128)
        private val NONE: Map<Char, Int> = emptyMap()
        private val BOLD_STYLES = setOf(0, 2, 4, 7, 9, 11)
        private val ITALIC_STYLES = setOf(1, 2, 10, 11)

        /** [text] in [variant]'s Unicode math alphabet, or null when style alone draws the variant. */
        fun map(text: String, variant: String): String? {
            val (letters, digits, holes) = when (variant) {
                "double-struck" -> Triple(0x1D538, 0x1D7D8, DOUBLE)
                "script" -> Triple(0x1D49C, -1, SCRIPT)
                "bold-script" -> Triple(0x1D4D0, -1, NONE)
                "fraktur" -> Triple(0x1D504, -1, FRAKTUR)
                "bold-fraktur" -> Triple(0x1D56C, -1, NONE)
                "sans-serif" -> Triple(0x1D5A0, 0x1D7E2, NONE)
                "bold-sans-serif" -> Triple(0x1D5D4, 0x1D7EC, NONE)
                "sans-serif-italic" -> Triple(0x1D608, -1, NONE)
                "sans-serif-bold-italic" -> Triple(0x1D63C, -1, NONE)
                "monospace" -> Triple(0x1D670, 0x1D7F6, NONE)
                else -> return null
            }
            val out = StringBuilder()
            var changed = false
            for (ch in text) {
                val cp = when (ch) {
                    in 'A'..'Z' -> holes[ch] ?: (letters + (ch - 'A'))
                    in 'a'..'z' -> holes[ch] ?: (letters + 26 + (ch - 'a'))
                    in '0'..'9' -> if (digits >= 0) digits + (ch - '0') else -1
                    else -> -1
                }
                if (cp >= 0) {
                    out.appendCodePoint(cp)
                    changed = true
                } else {
                    out.append(ch)
                }
            }
            return if (changed) out.toString() else null
        }

        /** Plain letters and (bold, italic) for math-alphabet [text], when no font can draw it. */
        fun plain(text: String): Triple<String, Boolean, Boolean>? {
            val out = StringBuilder()
            var bold = false
            var italic = false
            var changed = false
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                i += Character.charCount(cp)
                when (cp) {
                    in 0x1D400..0x1D6A3 -> {
                        val off = cp - 0x1D400
                        val idx = off % 52
                        out.append(if (idx < 26) 'A' + idx else 'a' + (idx - 26))
                        if (off / 52 in BOLD_STYLES) bold = true
                        if (off / 52 in ITALIC_STYLES) italic = true
                        changed = true
                    }
                    in 0x1D7CE..0x1D7FF -> {
                        val off = cp - 0x1D7CE
                        out.append('0' + off % 10)
                        if (off < 10 || off in 30..39) bold = true
                        changed = true
                    }
                    else -> out.appendCodePoint(cp)
                }
            }
            return if (changed) Triple(out.toString(), bold, italic) else null
        }
    }

    // --- Constants (Computer Modern's parameters, in em) ----------------------------------

    private const val MAX_DEPTH = 64
    private const val MAX_COLUMNS = 64
    private const val AXIS = 0.25f
    private const val XH = 0.431f
    private const val RULE = 0.045f
    private const val THIN = 3f / 18f
    private const val SCRIPT_SPACE = 0.05f
    private val LEVEL_SCALE = floatArrayOf(1f, 0.71f, 0.5f)
    private const val ALIGN_CLASS = "mwe-math-columnalign-"
    private const val SPACING_CLASS = "mwe-math-columnspacing-"
    private val NBSP = Char(0xA0)
    private val APPLY = c(0x2061)
    private val TILDE = c(0x0303)

    private val WS = Regex("\\s+")
    private val LENGTH = Regex("([+-]?)\\s*(\\d*\\.?\\d+)\\s*([a-z%]*)")
    private val PADDING_BOTTOM = Regex("padding-bottom\\s*:\\s*([^;]+)")

    private val KNOWN = setOf(
        "math", "mrow", "semantics", "annotation", "annotation-xml", "mstyle", "mpadded", "mphantom", "maction",
        "mi", "mn", "mo", "mtext", "ms", "mspace", "msub", "msup", "msubsup", "munder", "mover", "munderover",
        "mmultiscripts", "mprescripts", "none", "mfrac", "msqrt", "mroot", "mtable", "mtr", "mtd", "mlabeledtr",
        "menclose", "mfenced",
    )
    private val SKIP_SUBTREE = setOf("annotation", "annotation-xml")

    /** Elements drawn from exactly two children: numerator and denominator, radicand and index. */
    private val TWO_PART = setOf("mfrac", "mroot")
    private val FORCED_BREAKS = setOf("newline", "indentingnewline")
    private val ALWAYS_2D = setOf(
        "mfrac", "msqrt", "mroot", "mtable", "mtr", "mtd", "mlabeledtr", "menclose", "mmultiscripts",
        "msubsup", "munderover", "mfenced",
    )
    private val SCRIPTED = setOf("msub", "msup", "msubsup", "munder", "mover", "munderover", "mmultiscripts")
    private val TOKENS = setOf("mi", "mn", "mo", "mtext")
    private val INVISIBLE = (0x2061..0x2064).map { c(it) }.toSet()
    private val NOTATIONS = setOf(
        "box", "roundedbox", "circle", "left", "right", "top", "bottom", "actuarial", "madruwb", "radical",
        "longdiv", "phasorangle", "updiagonalstrike", "downdiagonalstrike", "verticalstrike",
        "horizontalstrike", "updiagonalarrow", "northeastarrow",
    )
    private val STRIKES = setOf(
        "updiagonalstrike", "downdiagonalstrike", "verticalstrike", "horizontalstrike", "updiagonalarrow", "northeastarrow",
    )

    private val INTEGRALS = setOf("∫", "∬", "∭", "∮", "∯", "∰", "∱", "∲", "∳", "⨌")
    private val LARGE_OPS = INTEGRALS + setOf("∑", "∏", "∐", "⋃", "⋂", "⋀", "⋁", "⨁", "⨂", "⨀", "⨄", "⨆", "⨉")
    private val MOVABLE = (LARGE_OPS - INTEGRALS) + setOf(
        "lim", "lim inf", "lim sup", "liminf", "limsup", "max", "min", "sup", "inf", "det", "gcd", "Pr",
        "argmax", "argmin", "inj lim", "proj lim",
    )
    private val RELATIONS = setOf(
        "=", "≠", "<", ">", "≤", "≥", "≦", "≧", "≮", "≯", "≰", "≱", "≈", "≉", "≡", "≢", "∼", "≃", "≄", "≅", "≇",
        "∝", "≪", "≫", "≺", "≻", "⪯", "⪰", "→", "←", "↔", "⇒", "⇐", "⇔", "⟶", "⟵", "⟷", "⟹", "⟸", "⟺",
        "↦", "↪", "↠", "↣", "↽", "⇀", "⇄", "⇉", "⇌", "⇕", "↑", "↓", "↗", "↘", "∈", "∉", "∋", "⊂", "⊆", "⊃",
        "⊇", "⊊", "⊋", "⊄", "⊏", "⊑", "⊐", "⊒", ":", ":=", "≔", "≜", "≐", "≝", "∣", "∤", "∥", "∦", "⊥", "⊢",
        "⊣", "⊨", "⊩", "∴", "∵", "≍", "⊲", "⊳", "⊴", "⊵", "⋈", "≗", "≙", "≚", "∽", "≊",
    )
    private val BINARIES = setOf(
        "+", "−", "-", "±", "∓", "×", "·", "÷", "∗", "⋅", "∘", "∙", "∩", "∪", "⊕", "⊖", "⊗", "⊘", "⊙", "∧", "∨",
        "∖", "⋆", "⋄", "⊎", "⊓", "⊔", "⊞", "⊟", "⊠", "⊡", "⨿", "†", "‡", "≀", "⋉", "⋊", "⋒", "⋓", "*",
    )
    private val OPEN_FENCES = setOf("(", "[", "{", "⟨", "〈", "⌊", "⌈", "⟦", "⦃", "⟮")
    private val CLOSE_FENCES = setOf(")", "]", "}", "⟩", "〉", "⌋", "⌉", "⟧", "⦄", "⟯", "!")
    private val FENCES = OPEN_FENCES + CLOSE_FENCES - "!" + setOf("|", "‖", "∣", "∥")
    private val BARS = setOf("|", "‖", "∣", "∥")
    private val VERTICAL_STRETCHY = FENCES + setOf("/", "\\", "∖", "↑", "↓", "↕", "⇑", "⇓", "⇕")
    private val BIN_BECOMES_ORD_AFTER = setOf(Cls.BIN, Cls.OP, Cls.REL, Cls.OPEN, Cls.PUNCT)
    private val HORIZONTAL_ARROWS = setOf("→", "←", "↔", "⟶", "⟵", "⟷", "⇒", "⟹", "⇌", "↦")

    private val LINE_MARKS = setOf("¯", "‾", "―", "_", c(0x0304), c(0x0305), "—", "−")
    private val OVER_BRACES = setOf("⏞", "⎴", "⏜")
    private val UNDER_BRACES = setOf("⏟", "⎵", "⏝")
    private val ARROW_ACCENTS = setOf("→", "←", "↔", c(0x20D7), c(0x20D6), c(0x20E1))
    private val SPACING_ACCENT: Map<String, String> = buildMap {
        for (k in listOf("^", "ˆ", c(0x0302))) put(k, "ˆ")
        for (k in listOf("~", "˜", c(0x0303))) put(k, "˜")
        for (k in listOf(".", "˙", c(0x0307))) put(k, "˙")
        for (k in listOf("..", "¨", c(0x0308))) put(k, "¨")
        for (k in listOf("ˇ", c(0x030C))) put(k, "ˇ")
        for (k in listOf("´", c(0x0301))) put(k, "´")
        for (k in listOf("`", c(0x0300))) put(k, "`")
        for (k in listOf("˘", c(0x0306))) put(k, "˘")
        for (k in listOf("˚", "°", c(0x030A))) put(k, "˚")
        for (k in listOf("→", c(0x20D7))) put(k, "→")
        for (k in listOf("←", c(0x20D6))) put(k, "←")
        for (k in listOf("↔", c(0x20E1))) put(k, "↔")
    }
    private val ACCENT_MARKS = SPACING_ACCENT.keys + LINE_MARKS + OVER_BRACES + UNDER_BRACES

    /** Named MathML spaces, in mu (1/18 em). */
    private val NAMED_SPACES = mapOf(
        "veryverythinmathspace" to 1f, "verythinmathspace" to 2f, "thinmathspace" to 3f, "mediummathspace" to 4f,
        "thickmathspace" to 5f, "verythickmathspace" to 6f, "veryverythickmathspace" to 7f,
        "negativeveryverythinmathspace" to -1f, "negativeverythinmathspace" to -2f, "negativethinmathspace" to -3f,
        "negativemediummathspace" to -4f, "negativethickmathspace" to -5f, "negativeverythickmathspace" to -6f,
        "negativeveryverythickmathspace" to -7f,
    )

    /**
     * TeX's inter-atom spacing (The TeXbook, ch. 18), in mu; rows are the left
     * atom, columns the right, in [Cls] order. Negative entries apply only at
     * script level 0 (TeX's parenthesized entries).
     */
    private val SPACING = intArrayOf(
        //       ORD OP BIN REL OPEN CLOSE PUNCT INNER
        /* ORD */ 0, 3, -4, -5, 0, 0, 0, -3,
        /* OP  */ 3, 3, 0, -5, 0, 0, 0, -3,
        /* BIN */ -4, -4, 0, 0, -4, 0, 0, -4,
        /* REL */ -5, -5, 0, 0, -5, 0, 0, -5,
        /* OPEN */ 0, 0, 0, 0, 0, 0, 0, 0,
        /* CLOSE */ 0, 3, -4, -5, 0, 0, 0, -3,
        /* PUNCT */ -3, -3, 0, -3, -3, -3, -3, -3,
        /* INNER */ -3, 3, -4, -5, -3, 0, -3, -3,
    )
}
