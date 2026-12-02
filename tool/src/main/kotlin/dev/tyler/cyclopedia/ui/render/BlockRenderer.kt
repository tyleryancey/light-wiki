package dev.tyler.cyclopedia.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import dev.tyler.cyclopedia.math.MathBox
import dev.tyler.cyclopedia.math.MathLayout
import dev.tyler.cyclopedia.model.Block
import dev.tyler.cyclopedia.model.FigureKind
import dev.tyler.cyclopedia.model.Formula
import dev.tyler.cyclopedia.model.InfoboxEntry
import dev.tyler.cyclopedia.model.InlineSpan
import dev.tyler.cyclopedia.model.ListItem
import dev.tyler.cyclopedia.lang.Strings
import dev.tyler.cyclopedia.ui.LocalStrings
import dev.tyler.cyclopedia.model.Script
import dev.tyler.cyclopedia.model.TableCell
import dev.tyler.cyclopedia.model.TableGrid
import kotlin.math.roundToInt

/**
 * ArticleDocument → Compose. The only place block rendering happens; nothing
 * above this file knows about Compose (the renderer seam).
 *
 * Every color comes from [LightThemeTokens]; sizes AND block spacing follow
 * [ArticleTypography] (the May css em hierarchy) scaled by the A/A percent —
 * spacing is em-derived so the whole page scales together. Images render in
 * grayscale; table colors become grays.
 */
@Composable
fun BlockRenderer(
    blocks: List<Block>,
    scalePercent: Int,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    items: List<RenderPlan.Item> = remember(blocks) { RenderPlan.items(blocks) },
    audioState: ArticleAudio.State = ArticleAudio.State(),
    onImageTap: (Block.Figure) -> Unit = {},
    onAudioTap: (Block.Audio) -> Unit = {},
    onLinkTap: (String) -> Unit = {},
) {
    val leadIndex = remember(blocks) { ArticleTypography.leadIndex(blocks) }
    LazyColumn(state = listState, modifier = modifier) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is RenderPlan.Item.Whole -> when (val block = item.block) {
                    is Block.Heading -> HeadingBlock(block, scalePercent)
                    is Block.Paragraph -> ParagraphBlock(block, item.blockIndex == leadIndex, scalePercent, onLinkTap)
                    is Block.Blockquote -> BlockquoteView(block, scalePercent, onLinkTap)
                    is Block.Hatnote -> HatnoteView(block, scalePercent, onLinkTap)
                    is Block.Figure -> BodyFigure(block, scalePercent, onImageTap)
                    is Block.Audio -> AudioView(block, audioState, scalePercent, onAudioTap)
                    is Block.InfoboxCard -> InfoboxCardView(block, scalePercent, onImageTap)
                    is Block.Table -> TableView(block, scalePercent)
                    is Block.Equation -> EquationView(block, scalePercent)
                    is Block.Notice -> NoticeView(block.text, scalePercent)
                    is Block.Banner -> BannerView(block, scalePercent, onLinkTap)
                    is Block.Preformatted -> PreformattedView(block, scalePercent)
                    is Block.Divider -> DividerView(scalePercent)
                    is Block.Omission -> OmissionView(block, scalePercent)
                    is Block.ListBlock -> Unit // expanded into ListRow items by RenderPlan
                }
                is RenderPlan.Item.ListRow -> ListRowView(
                    list = item.list,
                    index = item.item,
                    scalePercent = scalePercent,
                    lastInList = item.item == item.list.items.lastIndex,
                    onLinkTap = onLinkTap,
                )
            }
        }
    }
}

// --- Styles -----------------------------------------------------------------

/** An sp quantity as Dp, so em-derived spacing scales exactly with the text. */
@Composable
private fun Float.textDp(): Dp = with(LocalDensity.current) { this@textDp.sp.toDp() }

// Pure ArticleTypography arithmetic — reads nothing from composition.
private fun bodySize(scalePercent: Int): Float =
    ArticleTypography.spFor(ArticleTypography.BODY_EM, scalePercent)

/** Immutable and theme-independent — built once, not per recomposition. */
private val GRAYSCALE = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** Darkest a table shade may paint, so text over it stays readable in both palettes. */
private const val SHADE_ALPHA = 0.4f

/** Deepest nesting that still indents; deeper items keep the last indent rather than squeezing the text. */
private const val MAX_VISUAL_DEPTH = 4

/** The May css 0.05-grid-unit rule, from the content-secondary token (no color literals). */
@Composable
private fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.05f.gridUnitsAsDp())
            .alpha(0.35f)
            .background(LightThemeTokens.colors.contentSecondary),
    )
}

@Composable
private fun bodyStyle(em: Float, scalePercent: Int, lineHeight: Float = ArticleTypography.BODY_LINE_HEIGHT): TextStyle {
    val size = ArticleTypography.spFor(em, scalePercent)
    return LightThemeTokens.typography.paragraph.copy(
        fontSize = size.sp,
        lineHeight = (size * lineHeight).sp,
        color = LightThemeTokens.colors.content,
    )
}

@Composable
private fun mutedStyle(em: Float, scalePercent: Int): TextStyle =
    bodyStyle(em, scalePercent).copy(color = LightThemeTokens.colors.contentSecondary)

/**
 * Spans → styled text: bold, italic, real super/subscripts, muted asides,
 * flat math in the serif face. A drawn formula becomes an inline slot
 * (`formula<i>`) whose content [RichText] supplies.
 */
@Composable
private fun annotated(spans: List<InlineSpan>, onLink: ((String) -> Unit)? = null): AnnotatedString {
    val muted = LightThemeTokens.colors.contentSecondary
    val linkStyles = TextLinkStyles(
        style = SpanStyle(textDecoration = TextDecoration.Underline),
        // The press shows at once; the article opens after its disambiguation check.
        pressedStyle = SpanStyle(textDecoration = TextDecoration.Underline, background = muted.copy(alpha = 0.3f)),
    )
    return buildAnnotatedString {
        spans.forEachIndexed { index, span ->
            if (span.formula != null) {
                appendInlineContent(formulaSlot(index), span.text)
                return@forEachIndexed
            }
            // A hatnote link: underlined (never colored), announced as a link, opens its article.
            // Without a handler it is plain text — never an underline that does nothing.
            val link = span.link?.takeIf { onLink != null }
            if (link != null && onLink != null) {
                pushLink(LinkAnnotation.Clickable(tag = link, styles = linkStyles) { onLink(link) })
            }
            pushStyle(
                SpanStyle(
                    fontWeight = if (span.bold) FontWeight.Bold else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                    fontFamily = if (span.math) FontFamily.Serif else null,
                    color = if (span.muted) muted else androidx.compose.ui.graphics.Color.Unspecified,
                    baselineShift = when (span.script) {
                        Script.SUPER -> BaselineShift.Superscript
                        Script.SUB -> BaselineShift.Subscript
                        Script.NONE -> null
                    },
                    fontSize = if (span.script == Script.NONE) androidx.compose.ui.unit.TextUnit.Unspecified else ArticleTypography.SCRIPT_EM.em,
                ),
            )
            append(span.text)
            pop()
            if (link != null) pop()
        }
    }
}

private fun formulaSlot(index: Int) = "formula$index"

/**
 * Styled spans as text. Inline formulas sit in the line at the text's own
 * size, their baseline on the text's baseline, shrunk only if wider than the
 * line; display formulas (in a quote or a list item) stand on lines of their
 * own and follow the display rules ([RichSegments]).
 */
@Composable
private fun RichText(
    spans: List<InlineSpan>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    onLink: ((String) -> Unit)? = null,
) {
    if (spans.none { it.formula != null }) {
        Text(text = annotated(spans, onLink), style = style, modifier = modifier, textAlign = textAlign)
        return
    }
    if (spans.none { it.formula?.display == true }) {
        InlineRichText(spans, style, modifier, textAlign, onLink)
        return
    }
    val density = LocalDensity.current
    val gap = with(density) { (style.fontSize.toPx() * ArticleTypography.EQUATION_SPACING_EM).toDp() }
    Column(modifier = modifier) {
        for (segment in remember(spans) { RichSegments.split(spans) }) {
            when (segment) {
                is RichSegments.Segment.Text -> InlineRichText(segment.spans, style, Modifier.fillMaxWidth(), textAlign, onLink)
                is RichSegments.Segment.Display -> DisplayFormula(segment.formula, style, Modifier.padding(vertical = gap))
            }
        }
    }
}

/** A display formula inside running text, at the text's size: shrink to 70%, then scroll. */
@Composable
private fun DisplayFormula(formula: Formula, style: TextStyle, modifier: Modifier) {
    val sizePx = with(LocalDensity.current) { style.fontSize.toPx() }
    val box = remember(formula, sizePx) { MathLayout.layout(formula.element, sizePx, PaintMetrics, display = true) }
    if (box == null) {
        Text(
            text = LocalStrings.current.inlineEquationNotShown,
            style = style.copy(color = LightThemeTokens.colors.contentSecondary, fontStyle = FontStyle.Italic),
            modifier = modifier,
        )
        return
    }
    EquationBody(box, formula.text, modifier.fillMaxWidth())
}

/**
 * Spans in one Text with drawn formulas as inline content. Measures its own
 * width with BoxWithConstraints — a SubcomposeLayout, which cannot answer
 * intrinsic-size queries, so no parent here may ask for them.
 */
@Composable
private fun InlineRichText(
    spans: List<InlineSpan>,
    style: TextStyle,
    modifier: Modifier,
    textAlign: TextAlign?,
    onLink: ((String) -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier) {
        val inline = inlineFormulas(spans, style, constraints.maxWidth.toFloat())
        Text(text = annotated(spans, onLink), style = style, inlineContent = inline, textAlign = textAlign)
    }
}

@Composable
private fun inlineFormulas(spans: List<InlineSpan>, style: TextStyle, maxWidth: Float): Map<String, InlineTextContent> {
    val notShown = LocalStrings.current.inlineEquationNotShown
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val noteColor = LightThemeTokens.colors.contentSecondary
    val sizePx = with(density) { style.fontSize.toPx() }
    // Placeholders center on the text's own center: half the font's ascent
    // plus descent above the baseline. Measured without the paragraph's line
    // spacing, which is what the placeholder centers against.
    val center = remember(style, density) {
        val r = measurer.measure("x", style.copy(lineHeight = TextUnit.Unspecified))
        r.firstBaseline - r.size.height / 2f
    }
    val boxes: List<MathBox?> = remember(spans, sizePx) {
        spans.map { span -> span.formula?.let { MathLayout.layout(it.element, sizePx, PaintMetrics, display = false) } }
    }
    val out = HashMap<String, InlineTextContent>()
    spans.forEachIndexed { i, span ->
        val formula = span.formula ?: return@forEachIndexed
        val box = boxes[i]
        if (box == null) {
            val noteStyle = style.copy(
                color = noteColor,
                fontStyle = FontStyle.Italic,
                lineHeight = TextUnit.Unspecified,
            )
            val w = measurer.measure(notShown, noteStyle).size.width.toFloat()
            out[formulaSlot(i)] = InlineTextContent(
                Placeholder(with(density) { w.toSp() }, style.fontSize, PlaceholderVerticalAlign.TextCenter),
            ) { Text(text = notShown, style = noteStyle, maxLines = 1) }
            return@forEachIndexed
        }
        val scale = if (box.width > maxWidth && maxWidth > 0f) maxWidth / box.width else 1f
        val h = 2f * maxOf(box.ascent * scale - center, box.descent * scale + center, 1f)
        val w = maxOf(box.width * scale, 1f)
        out[formulaSlot(i)] = InlineTextContent(
            Placeholder(with(density) { w.toSp() }, with(density) { h.toSp() }, PlaceholderVerticalAlign.TextCenter),
        ) {
            MathCanvas(
                box = box,
                scale = scale,
                baseline = h / 2f + center,
                modifier = Modifier
                    .size(with(density) { w.toDp() }, with(density) { h.toDp() })
                    .semantics { contentDescription = formula.text },
            )
        }
    }
    return out
}


// --- Text blocks ------------------------------------------------------------

@Composable
private fun HeadingBlock(block: Block.Heading, scalePercent: Int) {
    val size = ArticleTypography.spFor(ArticleTypography.headingEm(block.level), scalePercent)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(
                top = (size * ArticleTypography.HEADING_TOP_EM).textDp(),
                bottom = (size * ArticleTypography.HEADING_BOTTOM_EM).textDp(),
            )
            .semantics(mergeDescendants = true) { heading() }, // one node a screen reader calls a heading
    ) {
        Text(
            text = block.text,
            style = LightThemeTokens.typography.paragraph.copy(
                fontSize = size.sp,
                lineHeight = (size * ArticleTypography.HEADING_LINE_HEIGHT).sp,
                fontWeight = FontWeight.Bold,
                fontStyle = if (ArticleTypography.headingItalic(block.level)) FontStyle.Italic else null,
                color = LightThemeTokens.colors.content,
            ),
        )
        if (block.level == 2) {
            Hairline(Modifier.padding(top = 0.3f.gridUnitsAsDp()))
        }
    }
}

@Composable
private fun ParagraphBlock(block: Block.Paragraph, isLead: Boolean, scalePercent: Int, onLinkTap: (String) -> Unit) {
    val em = if (isLead) ArticleTypography.LEAD_EM else ArticleTypography.BODY_EM
    RichText(
        spans = block.spans,
        onLink = onLinkTap, // a cross-reference note ("see …") can sit inside a paragraph
        style = bodyStyle(em, scalePercent),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (bodySize(scalePercent) * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    )
}

/** "Main article: …", "Not to be confused with …": a small italic aside whose links open the articles it names. */
@Composable
private fun HatnoteView(block: Block.Hatnote, scalePercent: Int, onLinkTap: (String) -> Unit) {
    RichText(
        spans = block.spans,
        onLink = onLinkTap,
        style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontStyle = FontStyle.Italic),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (bodySize(scalePercent) * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    )
}

/** A one-line stand-in for something this tool cannot show — it says so, in place. */
@Composable
private fun NoticeView(text: String, scalePercent: Int) {
    Text(
        text = text,
        style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontStyle = FontStyle.Italic),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (bodySize(scalePercent) * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    )
}

/**
 * A display equation, drawn in two dimensions and centered. One wider than
 * the screen shrinks to [MathLayout.MIN_DISPLAY_SCALE] of its size, then
 * scrolls sideways rather than shrinking further.
 */
@Composable
private fun EquationView(block: Block.Equation, scalePercent: Int) {
    val density = LocalDensity.current
    val sizePx = with(density) { ArticleTypography.spFor(ArticleTypography.EQUATION_EM, scalePercent).sp.toPx() }
    val box = remember(block.formula, sizePx) {
        MathLayout.layout(block.formula.element, sizePx, PaintMetrics, display = true)
    }
    if (box == null) {
        NoticeView(listOfNotNull(LocalStrings.current.equationNotShown, block.label).joinToString(" "), scalePercent)
        return
    }
    val body = bodySize(scalePercent)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(
                top = (body * ArticleTypography.EQUATION_SPACING_EM).textDp(),
                bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp(),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EquationBody(box, block.formula.text, Modifier.weight(1f))
        // The number stays put at the right, outside the sideways scroll, as the page sets it.
        block.label?.let { label ->
            Text(
                text = label,
                style = bodyStyle(ArticleTypography.BODY_EM, scalePercent),
                maxLines = 1,
                modifier = Modifier.padding(start = (body * ArticleTypography.EQUATION_LABEL_GAP_EM).textDp()),
            )
        }
    }
}

/** The drawn formula: centered when it fits (after shrinking to [MathLayout.MIN_DISPLAY_SCALE]), else scrolled sideways. */
@Composable
private fun EquationBody(box: MathBox, description: String, modifier: Modifier) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val available = constraints.maxWidth.toFloat()
        val scale = MathLayout.displayScale(box.width, available)
        val w = box.width * scale
        val canvas = Modifier
            .size(with(density) { w.toDp() }, with(density) { (box.height * scale).toDp() })
            .semantics { contentDescription = description }
        if (w <= available) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                MathCanvas(box, scale, box.ascent * scale, canvas)
            }
        } else {
            Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                MathCanvas(box, scale, box.ascent * scale, canvas)
            }
        }
    }
}

/** An article message box ("This article needs additional citations"): framed, muted, unlinked. */
@Composable
private fun BannerView(block: Block.Banner, scalePercent: Int, onLinkTap: (String) -> Unit) {
    val body = bodySize(scalePercent)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    ) {
        RichText(
            spans = block.spans,
            onLink = onLinkTap,
            style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent),
            modifier = Modifier
                .fillMaxWidth()
                .border(0.05f.gridUnitsAsDp(), LightThemeTokens.colors.contentSecondary.copy(alpha = 0.5f))
                .padding(horizontal = 0.5f.gridUnitsAsDp(), vertical = 0.35f.gridUnitsAsDp()),
        )
    }
}

/** Code or verse set in `<pre>`: monospace, lines kept, scrolls sideways rather than rewrapping. */
@Composable
private fun PreformattedView(block: Block.Preformatted, scalePercent: Int) {
    val body = bodySize(scalePercent)
    Text(
        text = block.text,
        style = bodyStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontFamily = FontFamily.Monospace),
        softWrap = false,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp())
            .horizontalScroll(rememberScrollState()),
    )
}

@Composable
private fun DividerView(scalePercent: Int) {
    val body = bodySize(scalePercent)
    Hairline(
        Modifier
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    )
}

/** What the reader leaves out, said where it was: a rule, then one plain line per kind. */
@Composable
private fun OmissionView(block: Block.Omission, scalePercent: Int) {
    val body = bodySize(scalePercent)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    ) {
        Hairline()
        block.lines(LocalStrings.current).forEach { line ->
            Text(
                text = line,
                style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontStyle = FontStyle.Italic),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 0.3f.gridUnitsAsDp()),
            )
        }
    }
}

@Composable
private fun BlockquoteView(block: Block.Blockquote, scalePercent: Int, onLinkTap: (String) -> Unit) {
    val body = bodySize(scalePercent)
    // The May css bar is full-strength ink (`--ink`), not the muted rule color.
    // Drawn behind the text rather than sized by an IntrinsicSize.Min row: a
    // quote holding a drawn formula measures through BoxWithConstraints, which
    // throws on intrinsic queries (it closed the reader on Pi's Gauss–Legendre quote).
    val ink = LightThemeTokens.colors.content
    val bar = 0.15f.gridUnitsAsDp()
    RichText(
        spans = block.spans,
        onLink = onLinkTap,
        style = bodyStyle(ArticleTypography.BODY_EM, scalePercent).copy(fontStyle = FontStyle.Italic),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp())
            .drawBehind { drawRect(ink, size = Size(bar.toPx(), size.height)) }
            .padding(start = bar + (body * ArticleTypography.BLOCKQUOTE_INSET_EM).textDp()),
    )
}

// --- Lists ------------------------------------------------------------------

@Composable
private fun ListRowView(
    list: Block.ListBlock,
    index: Int,
    scalePercent: Int,
    lastInList: Boolean,
    onLinkTap: (String) -> Unit,
) {
    val body = bodySize(scalePercent)
    val blockEnd = if (lastInList) {
        Modifier.padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp())
    } else {
        Modifier
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .then(blockEnd),
    ) {
        ListItemTree(list.items[index], marker(list.ordered, index, depth = 0), depth = 0, scalePercent, onLinkTap)
    }
}

/** An item and everything nested under it, each level indented (to a cap), each list numbered its own way. */
@Composable
private fun ListItemTree(item: ListItem, marker: String, depth: Int, scalePercent: Int, onLinkTap: (String) -> Unit) {
    ListItemRow(item, marker, indentEm = minOf(depth, MAX_VISUAL_DEPTH) * ArticleTypography.LIST_INDENT_EM, scalePercent, onLinkTap)
    item.children.forEachIndexed { childIndex, child ->
        ListItemTree(child, marker(item.childrenOrdered, childIndex, depth + 1), depth + 1, scalePercent, onLinkTap)
    }
}

private fun marker(ordered: Boolean, index: Int, depth: Int): String = when {
    ordered -> "${index + 1}."
    depth == 0 -> "–"
    else -> "◦"
}

@Composable
private fun ListItemRow(item: ListItem, marker: String, indentEm: Float, scalePercent: Int, onLinkTap: (String) -> Unit) {
    val body = bodySize(scalePercent)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = (body * indentEm).textDp(),
                bottom = (body * ArticleTypography.LIST_ITEM_SPACING_EM).textDp(),
            ),
    ) {
        // Min-width gutter in ems: wide markers ("10.") push text instead of wrapping.
        Text(
            text = marker,
            style = bodyStyle(ArticleTypography.BODY_EM, scalePercent),
            modifier = Modifier.widthIn(min = (body * ArticleTypography.MARKER_GUTTER_EM).textDp()),
        )
        RichText(
            spans = item.spans,
            onLink = onLinkTap,
            style = bodyStyle(ArticleTypography.BODY_EM, scalePercent),
        )
    }
}

// --- Figures and media ------------------------------------------------------

private sealed interface ImageLoad {
    data object Loading : ImageLoad
    data class Ready(val bitmap: ImageBitmap) : ImageLoad
    data object Failed : ImageLoad
}

@Composable
private fun BodyFigure(block: Block.Figure, scalePercent: Int, onTap: (Block.Figure) -> Unit) {
    val body = bodySize(scalePercent)
    FigureContent(
        figure = block,
        scalePercent = scalePercent,
        onTap = onTap,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    )
}

/**
 * One picture: the image in grayscale, a locator pin if it has one, its
 * caption, and the note its kind owes (a map's data credit, a video's
 * "not shown"). Failure drops the WHOLE figure — image and caption
 * together (§10.8). Tapping a loaded image opens it full screen.
 */
@Composable
private fun FigureContent(
    figure: Block.Figure,
    scalePercent: Int,
    onTap: (Block.Figure) -> Unit,
    modifier: Modifier = Modifier,
) {
    val load = produceState<ImageLoad>(ImageLoad.Loading, figure.src) {
        value = Images.load(figure.src)?.let { ImageLoad.Ready(it) } ?: ImageLoad.Failed
    }.value
    if (load is ImageLoad.Failed) return

    val aspect = if ((figure.width ?: 0) > 0 && (figure.height ?: 0) > 0) {
        figure.width!!.toFloat() / figure.height!!.toFloat()
    } else {
        null
    }
    Column(modifier = modifier) {
        when (load) {
            is ImageLoad.Loading -> if (aspect != null) {
                // Aspect-ratio placeholder: correct space reserved, no mid-article gap.
                Box(modifier = Modifier.fillMaxWidth().aspectRatio(aspect))
            }
            is ImageLoad.Ready -> {
                val ink = LightThemeTokens.colors.content
                val paper = LightThemeTokens.colors.background
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .lightClickable { onTap(figure) },
                ) {
                    Image(
                        bitmap = load.bitmap,
                        contentDescription = figure.caption ?: figure.alt ?: tapDescription(figure.kind, LocalStrings.current),
                        contentScale = ContentScale.FillWidth,
                        colorFilter = GRAYSCALE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (figure.markers.isNotEmpty()) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val r = size.minDimension * 0.025f + 2f
                            for (pin in figure.markers) {
                                val center = Offset(pin.x * size.width, pin.y * size.height)
                                drawCircle(color = paper, radius = r * 1.6f, center = center)
                                drawCircle(color = ink, radius = r, center = center)
                            }
                        }
                    }
                }
                // Caption only once the image exists — no transient orphan
                // caption while loading or during a slow failure (M6 review).
                figure.caption?.let { caption ->
                    Text(
                        text = caption,
                        style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent),
                        modifier = Modifier.padding(top = 0.3f.gridUnitsAsDp()),
                    )
                }
                when (figure.kind) {
                    FigureKind.MAP -> Text(
                        text = LocalStrings.current.mapCredit,
                        style = mutedStyle(ArticleTypography.CAPTION_EM * 0.85f, scalePercent),
                        modifier = Modifier.padding(top = 0.15f.gridUnitsAsDp()),
                    )
                    FigureKind.VIDEO_STILL -> Text(
                        text = LocalStrings.current.videoNotShown,
                        style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontStyle = FontStyle.Italic),
                        modifier = Modifier.padding(top = 0.15f.gridUnitsAsDp()),
                    )
                    FigureKind.IMAGE -> Unit
                }
            }
            is ImageLoad.Failed -> Unit // unreachable (early return)
        }
    }
}

private fun tapDescription(kind: FigureKind, strings: Strings): String = when (kind) {
    FigureKind.MAP -> strings.map
    FigureKind.VIDEO_STILL -> strings.videoStill
    FigureKind.IMAGE -> strings.image
}

/** A Commons recording: tap to play, tap again to pause. Nothing plays on its own. */
@Composable
private fun AudioView(
    block: Block.Audio,
    state: ArticleAudio.State,
    scalePercent: Int,
    onTap: (Block.Audio) -> Unit,
) {
    val body = bodySize(scalePercent)
    val playing = state.src == block.src && state.playing
    val failed = block.src in state.failed
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp())
            .lightClickable { onTap(block) },
    ) {
        LightIcon(
            icon = if (playing) LightIcons.PAUSE else LightIcons.PLAY,
            size = 1.6f,
            contentDescription = LocalStrings.current.let { if (playing) it.fill(it.pause, block.title) else it.fill(it.play, block.title) },
        )
        Column(modifier = Modifier.padding(start = 0.6f.gridUnitsAsDp())) {
            val duration = block.durationSeconds?.let { " · " + formatDuration(it) } ?: ""
            Text(
                text = block.title + duration,
                style = bodyStyle(ArticleTypography.BODY_EM, scalePercent).copy(fontWeight = FontWeight.Bold),
            )
            block.caption?.let { Text(text = it, style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent)) }
            if (failed) {
                Text(
                    text = LocalStrings.current.recordingFailed,
                    style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontStyle = FontStyle.Italic),
                )
            }
        }
    }
}

internal fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return if (s >= 3600) {
        "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
    } else {
        "%d:%02d".format(s / 60, s % 60)
    }
}

// --- Infobox ----------------------------------------------------------------

@Composable
private fun InfoboxCardView(block: Block.InfoboxCard, scalePercent: Int, onImageTap: (Block.Figure) -> Unit) {
    if (block.title == null && block.entries.isEmpty()) return
    val body = bodySize(scalePercent)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    ) {
        Hairline()
        block.title?.let { title ->
            Text(
                text = title,
                style = bodyStyle(ArticleTypography.INFOBOX_EM, scalePercent).copy(fontWeight = FontWeight.Bold),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 0.4f.gridUnitsAsDp()),
                textAlign = TextAlign.Center,
            )
            Hairline()
        }
        block.entries.forEach { entry ->
            when (entry) {
                is InfoboxEntry.Row -> Column(modifier = Modifier.padding(vertical = 0.3f.gridUnitsAsDp())) {
                    Text(
                        text = entry.label,
                        style = mutedStyle(ArticleTypography.CAPTION_EM, scalePercent).copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = entry.value,
                        style = bodyStyle(ArticleTypography.INFOBOX_EM, scalePercent),
                    )
                }
                is InfoboxEntry.Header -> Column(modifier = Modifier.padding(top = 0.5f.gridUnitsAsDp())) {
                    Hairline()
                    Text(
                        text = entry.text,
                        style = bodyStyle(ArticleTypography.INFOBOX_EM, scalePercent).copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 0.3f.gridUnitsAsDp()),
                    )
                }
                is InfoboxEntry.Media -> FigureContent(
                    figure = entry.figure,
                    scalePercent = scalePercent,
                    onTap = onImageTap,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 0.4f.gridUnitsAsDp()),
                )
            }
        }
        Hairline()
    }
}

// --- Tables -----------------------------------------------------------------

/** One cell placed on the expanded grid, with the spans it actually covers there. */
private data class PlacedCell(val cell: TableCell, val row: Int, val column: Int, val rowSpan: Int, val colSpan: Int)

private fun placedCells(grid: List<List<TableGrid.Slot?>>): List<PlacedCell> = buildList {
    grid.forEachIndexed { r, row ->
        row.forEachIndexed { c, slot ->
            if (slot != null && slot.originRow == r && slot.originColumn == c) {
                fun covers(s: TableGrid.Slot?) = s != null && s.originRow == r && s.originColumn == c
                var cs = 1
                while (c + cs < row.size && covers(row[c + cs])) cs++
                var rs = 1
                while (r + rs < grid.size && covers(grid[r + rs][c])) rs++
                add(PlacedCell(slot.cell, r, c, rs, cs))
            }
        }
    }
}

/**
 * A real grid: columns share one width down the whole table, cells keep
 * their row and column spans, colored cells become grays. The table
 * scrolls sideways when it is wider than the screen.
 */
@Composable
private fun TableView(block: Block.Table, scalePercent: Int) {
    val grid = remember(block) { TableGrid.expand(block.rows) }
    if (grid.isEmpty() || grid[0].isEmpty()) return
    val cells = remember(grid) { placedCells(grid) }
    val body = bodySize(scalePercent)
    val style = bodyStyle(ArticleTypography.CAPTION_EM, scalePercent)
    val headerStyle = style.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val padH = 0.35f.gridUnitsAsDp()
    val padV = 0.2f.gridUnitsAsDp()
    val minDp = (body * ArticleTypography.TABLE_COLUMN_MIN_EM).textDp()
    val maxDp = (body * ArticleTypography.TABLE_COLUMN_MAX_EM).textDp()
    val widths = remember(grid, scalePercent, density) {
        val pad = with(density) { padH.toPx() } * 2f
        TableGrid.columnWidths(
            grid = grid,
            minPx = with(density) { minDp.toPx() },
            maxPx = with(density) { maxDp.toPx() },
        ) { cell -> measurer.measure(cell.text, if (cell.header) headerStyle else style).size.width + pad + 1f }
    }
    val lineColor = LightThemeTokens.colors.contentSecondary.copy(alpha = 0.35f)
    val ink = LightThemeTokens.colors.content
    val hair = 0.05f.gridUnitsAsDp()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 1f.gridUnitsAsDp())
            .padding(bottom = (body * ArticleTypography.PARAGRAPH_SPACING_EM).textDp()),
    ) {
        block.caption?.let {
            Text(text = it, style = headerStyle, modifier = Modifier.padding(bottom = 0.3f.gridUnitsAsDp()))
        }
        Layout(
            content = {
                cells.forEach { p ->
                    Text(
                        text = p.cell.text,
                        style = if (p.cell.header) headerStyle else style,
                        modifier = Modifier.padding(horizontal = padH, vertical = padV),
                    )
                }
                cells.forEach { p ->
                    val shade = p.cell.shade
                    Box(
                        modifier = Modifier
                            .border(hair, lineColor)
                            .then(if (shade != null) Modifier.background(ink.copy(alpha = shade * SHADE_ALPHA)) else Modifier),
                    )
                }
            },
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) { measurables, _ ->
            val n = cells.size
            val colX = IntArray(widths.size + 1)
            for (i in widths.indices) colX[i + 1] = colX[i] + widths[i].roundToInt()
            val texts = cells.mapIndexed { i, p ->
                val w = colX[p.column + p.colSpan] - colX[p.column]
                measurables[i].measure(Constraints(minWidth = w, maxWidth = w))
            }
            val rowH = IntArray(grid.size)
            cells.forEachIndexed { i, p -> if (p.rowSpan == 1) rowH[p.row] = maxOf(rowH[p.row], texts[i].height) }
            cells.forEachIndexed { i, p ->
                if (p.rowSpan > 1) {
                    val covered = (p.row until p.row + p.rowSpan).sumOf { rowH[it] }
                    if (texts[i].height > covered) rowH[p.row + p.rowSpan - 1] += texts[i].height - covered
                }
            }
            val rowY = IntArray(grid.size + 1)
            for (r in grid.indices) rowY[r + 1] = rowY[r] + rowH[r]
            val backgrounds = cells.mapIndexed { i, p ->
                val w = colX[p.column + p.colSpan] - colX[p.column]
                val h = rowY[p.row + p.rowSpan] - rowY[p.row]
                measurables[n + i].measure(Constraints.fixed(w, h))
            }
            layout(colX.last(), rowY.last()) {
                cells.forEachIndexed { i, p -> backgrounds[i].place(colX[p.column], rowY[p.row]) }
                cells.forEachIndexed { i, p -> texts[i].place(colX[p.column], rowY[p.row]) }
            }
        }
    }
}
