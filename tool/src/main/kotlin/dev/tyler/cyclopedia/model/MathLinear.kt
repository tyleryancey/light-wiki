package dev.tyler.cyclopedia.model

import dev.tyler.cyclopedia.math.MathLayout
import dev.tyler.cyclopedia.parser.HtmlNode
import dev.tyler.cyclopedia.parser.HtmlNode.Element
import dev.tyler.cyclopedia.parser.HtmlNode.TextNode

/**
 * Native MathML → one line of styled text. Since autumn 2026 Wikipedia
 * sends every equation as MathML only (no fallback image, no TeX source),
 * so this is the tool's whole math renderer: fractions become (a)/(b),
 * roots √(x), scripts real superscript/subscript spans, accents combining
 * marks. Tables (matrices, aligned systems, cases) have no faithful line
 * form — [spans] returns null and the caller leaves a "not shown" note.
 *
 * Pure JVM and iterative-safe in practice: recursion follows MathML
 * nesting, which is shallow (MathJax output is ~15 levels), and is capped.
 */
object MathLinear {

    fun isDisplay(math: Element): Boolean =
        math.attrs["display"] == "block" || "mwe-math-element-block" in math.classes

    /** The equation as spans, or null when it holds a table a line cannot carry. */
    fun spans(math: Element, bold: Boolean = false): List<InlineSpan>? {
        val out = Builder(bold)
        if (!row(math.elementChildren(), out, Ctx(), 0)) return null
        return out.finish().takeIf { list -> list.any { it.text.isNotBlank() } }
    }

    /**
     * A one-line reading of [math] for screen readers and plain text: the
     * linear form, or for tables (which have none) their tokens in order.
     * Empty when the formula has nothing to read; the caller names it in the
     * page's language.
     */
    fun reading(math: Element): String {
        spans(math)?.joinToString("") { it.text }?.takeIf { it.isNotBlank() }?.let { return it }
        val words = ArrayList<String>()
        val stack = ArrayDeque<Element>()
        stack.addLast(math)
        while (stack.isNotEmpty()) {
            val el = stack.removeLast()
            if (el.name in SKIPPED) continue
            if (el.name in TOKEN_ELEMENTS) {
                val t = tokenText(el).replace('\u00A0', ' ').trim()
                if (t.isNotEmpty() && invisible(t) == null) words.add(t)
                continue
            }
            for (c in el.elementChildren().reversed()) stack.addLast(c)
        }
        return words.joinToString(" ")
    }

    // --- Context and output ------------------------------------------------

    private data class Ctx(val script: Script = Script.NONE)

    private class Builder(val bold: Boolean) {
        val pieces = ArrayList<InlineSpan>()
        fun text(t: String, ctx: Ctx, italic: Boolean = false) {
            if (t.isNotEmpty()) pieces.add(InlineSpan(t, bold = bold, italic = italic, script = ctx.script))
        }
        fun length(): Int = pieces.sumOf { it.text.length }
        fun finish(): List<InlineSpan> {
            val merged = ArrayList<InlineSpan>()
            for (p in pieces) {
                val last = merged.lastOrNull()
                if (last != null && last.italic == p.italic && last.bold == p.bold && last.script == p.script) {
                    merged[merged.lastIndex] = last.copy(text = last.text + p.text)
                } else {
                    merged.add(p)
                }
            }
            if (merged.isNotEmpty()) {
                merged[0] = merged[0].copy(text = merged[0].text.trimStart())
                merged[merged.lastIndex] = merged.last().copy(text = merged.last().text.trimEnd())
            }
            return merged.filter { it.text.isNotEmpty() }
        }
    }

    private const val MAX_DEPTH = 64

    private val TABLE_ELEMENTS = setOf("mtable", "mtr", "mtd", "mlabeledtr")
    private val TOKEN_ELEMENTS = setOf("mi", "mn", "mo", "mtext", "ms")
    private val SKIPPED = setOf("mphantom", "merror", "annotation", "annotation-xml", "none", "mprescripts")

    private val RELATIONS = setOf(
        "=", "≠", "<", ">", "≤", "≥", "≈", "≡", "∼", "≅", "∝", "≪", "≫", "→", "←", "↔", "⇒", "⇐", "⇔",
        "⟶", "⟵", "⟷", "⟹", "⟸", "⟺", "↦", "∈", "∉", "⊂", "⊆", "⊃", "⊇", ":=", "≔", "≜", "≐",
    )
    private val BINARIES = setOf("+", "−", "-", "±", "∓", "×", "·", "÷", "∗", "⋅", "∘", "∩", "∪", "⊕", "⊗", "∧", "∨")

    /** Invisible operators: function application reads as a space, the rest as nothing. */
    private fun invisible(op: String): String? = when (op) {
        "\u2061" -> " "
        "\u2062", "\u2063", "\u2064" -> ""
        else -> null
    }

    // --- Rows: the spacing decisions live here ----------------------------

    /** Linearizes [children] as one row; false when a table was met. */
    private fun row(children: List<Element>, out: Builder, ctx: Ctx, depth: Int): Boolean {
        if (depth > MAX_DEPTH) return true
        var prevWasOpOrStart = true
        for (child in children) {
            val op = operatorText(child)
            if (op != null) {
                val hidden = invisible(op)
                if (hidden != null) {
                    out.text(hidden, ctx)
                    continue
                }
                val spaced = ctx.script == Script.NONE
                when {
                    op in RELATIONS && spaced -> out.text(" $op ", ctx)
                    op in BINARIES && spaced && !prevWasOpOrStart -> out.text(" $op ", ctx)
                    op == "," && spaced -> out.text(", ", ctx)
                    else -> out.text(op, ctx)
                }
                prevWasOpOrStart = op !in CLOSE_FENCES
                continue
            }
            if (!node(child, out, ctx, depth + 1)) return false
            prevWasOpOrStart = false
        }
        return true
    }

    private val CLOSE_FENCES = setOf(")", "]", "}", "⟩", "|", "‖", "⌋", "⌉")

    /** The operator text when [el] is an `<mo>` (possibly wrapped in single-child mrows). */
    private fun operatorText(el: Element): String? {
        var e = el
        while (e.name == "mrow" || e.name == "mstyle") {
            val kids = e.elementChildren()
            if (kids.size != 1) return null
            e = kids[0]
        }
        return if (e.name == "mo") tokenText(e).trim().ifEmpty { null } else null
    }

    // --- Nodes --------------------------------------------------------------

    private fun node(el: Element, out: Builder, ctx: Ctx, depth: Int): Boolean {
        if (depth > MAX_DEPTH) return true
        val kids = el.elementChildren()
        return when (el.name) {
            in TABLE_ELEMENTS -> false
            in SKIPPED -> true
            in TOKEN_ELEMENTS -> {
                token(el, out, ctx)
                true
            }
            "mspace" -> {
                if (emWidth(el.attrs["width"]) >= 0.25f) out.text(" ", ctx)
                true
            }
            "msup" -> base(kids, 0, out, ctx, depth) && script(kids, 1, Script.SUPER, out, ctx, depth)
            "msub" -> base(kids, 0, out, ctx, depth) && script(kids, 1, Script.SUB, out, ctx, depth)
            "msubsup" -> base(kids, 0, out, ctx, depth) &&
                script(kids, 1, Script.SUB, out, ctx, depth) && script(kids, 2, Script.SUPER, out, ctx, depth)
            "munder" -> base(kids, 0, out, ctx, depth) && script(kids, 1, Script.SUB, out, ctx, depth)
            "munderover" -> base(kids, 0, out, ctx, depth) &&
                script(kids, 1, Script.SUB, out, ctx, depth) && script(kids, 2, Script.SUPER, out, ctx, depth)
            "mover" -> over(kids, out, ctx, depth)
            "mfrac" -> {
                if (kids.size < 2) return row(kids, out, ctx, depth)
                grouped(kids[0], out, ctx, depth) && run { out.text("/", ctx); true } &&
                    grouped(kids[1], out, ctx, depth)
            }
            "msqrt" -> {
                out.text("√", ctx)
                val inner = if (kids.size == 1) kids[0] else Element("mrow", emptyMap(), kids)
                grouped(inner, out, ctx, depth)
            }
            "mroot" -> {
                if (kids.size < 2) return row(kids, out, ctx, depth)
                if (!node(kids[1], out, Ctx(Script.SUPER), depth + 1)) return false
                out.text("√", ctx)
                grouped(kids[0], out, ctx, depth)
            }
            else -> row(kids, out, ctx, depth) // mrow, mstyle, mpadded, menclose, math, unknown
        }
    }

    private fun base(kids: List<Element>, i: Int, out: Builder, ctx: Ctx, depth: Int): Boolean =
        kids.getOrNull(i)?.let { node(it, out, ctx, depth + 1) } ?: true

    private fun script(kids: List<Element>, i: Int, script: Script, out: Builder, ctx: Ctx, depth: Int): Boolean =
        kids.getOrNull(i)?.let { node(it, out, Ctx(script), depth + 1) } ?: true

    /** Parenthesizes [el] unless it is a single token (or a scripted single token). */
    private fun grouped(el: Element, out: Builder, ctx: Ctx, depth: Int): Boolean {
        val atomic = isAtomic(el)
        if (!atomic) out.text("(", ctx)
        val ok = node(el, out, ctx, depth + 1)
        if (!atomic) out.text(")", ctx)
        return ok
    }

    private fun isAtomic(el: Element): Boolean {
        var e = el
        while (e.name == "mrow" || e.name == "mstyle" || e.name == "mpadded") {
            val kids = e.elementChildren()
            if (kids.size != 1) return false
            e = kids[0]
        }
        return when (e.name) {
            "mi", "mn", "mtext" -> true
            "msup", "msub", "msubsup" -> e.elementChildren().firstOrNull()?.let(::isAtomic) ?: true
            else -> false
        }
    }

    /** `<mover>`: an accent combines onto its base; anything else is a superscript limit. */
    private fun over(kids: List<Element>, out: Builder, ctx: Ctx, depth: Int): Boolean {
        if (kids.size < 2) return row(kids, out, ctx, depth)
        val accent = operatorText(kids[1])?.let(::combiningMark)
        if (accent != null) {
            val baseOut = Builder(out.bold)
            if (!node(kids[0], baseOut, ctx, depth + 1)) return false
            val baseSpans = baseOut.finish()
            val baseText = baseSpans.joinToString("") { it.text }
            val perChar = accent == OVERLINE
            if (perChar || baseText.codePointCount(0, baseText.length) == 1) {
                for (span in baseSpans) {
                    val marked = if (perChar) span.text.map { "$it$accent" }.joinToString("") else span.text + accent
                    out.pieces.add(span.copy(text = marked, script = ctx.script))
                }
                return true
            }
            out.pieces.addAll(baseSpans)
            return node(kids[1], out, Ctx(Script.SUPER), depth + 1)
        }
        return base(kids, 0, out, ctx, depth) && script(kids, 1, Script.SUPER, out, ctx, depth)
    }

    private const val OVERLINE = "\u0305"

    private fun combiningMark(op: String): String? = when (op) {
        "^", "ˆ", "\u0302" -> "\u0302"
        "‾", "¯", "_", "\u0305" -> OVERLINE
        "~", "˜", "\u0303" -> "\u0303"
        "→", "\u20D7" -> "\u20D7"
        "˙", ".", "\u0307" -> "\u0307"
        "¨", "..", "\u0308" -> "\u0308"
        else -> null
    }

    // --- Tokens -------------------------------------------------------------

    private fun token(el: Element, out: Builder, ctx: Ctx) {
        val raw = tokenText(el)
        val text = when (el.name) {
            "mtext" -> raw.replace('\u00A0', ' ')
            "mo" -> invisible(raw.trim()) ?: raw.trim()
            else -> raw.trim()
        }
        if (text.isEmpty()) return
        val variant = el.attrs["mathvariant"]
        val italic = el.name == "mi" && variant == null && el.attrs["data-mjx-variant"] == null &&
            text.codePointCount(0, text.length) == 1 && !MathLayout.isStyledLetter(text.codePointAt(0))
        if (variant != null && "bold" in variant) {
            out.pieces.add(InlineSpan(text, bold = true, italic = "italic" in variant, script = ctx.script))
        } else {
            out.text(text, ctx, italic)
        }
    }

    private fun tokenText(el: Element): String = buildString {
        val stack = ArrayDeque<HtmlNode>(el.children.reversed())
        while (stack.isNotEmpty()) {
            when (val n = stack.removeLast()) {
                is TextNode -> append(n.text)
                is Element -> n.children.reversed().forEach(stack::addLast)
            }
        }
    }

    private fun emWidth(width: String?): Float {
        val w = width?.trim() ?: return 0f
        return when {
            w.endsWith("em") -> w.removeSuffix("em").toFloatOrNull() ?: 0f
            w.endsWith("ex") -> (w.removeSuffix("ex").toFloatOrNull() ?: 0f) / 2f
            else -> 0f
        }
    }

    private fun Element.elementChildren(): List<Element> = children.filterIsInstance<Element>()
}
