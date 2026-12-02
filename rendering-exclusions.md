# Cyclopedia — rendering exclusions inventory (v7)

What the article/disambiguation pipeline drops, strips, transforms, or leaves
out. A living doc — keep it in sync when `ArticlePipeline`, `DisambigParser`,
`ArticleDocument`, or the renderer change. Successor to the v3 inventory from
the May 2026 Phase-1 prototype (a private WebView-era donor, read-only);
v3's §10 open decisions are resolved in §10 below per `docs/03-v1-spec.md` §1.

**v5 (2026-11-28, v1 refresh):** Wikipedia's markup moved under the shipped
v1 (thumbnails on `thumb.wikimedia.org` with tracking parameters; math as
native MathML with no image fallback), and round-1 work landed with the fix:
galleries, Not-to-be-confused notes, aligned tables with spans and gray
shading, h5/h6, deep lists, super/subscripts, linearized equations, audio,
video stills and maps. Every section below that changed says so.

**v6 (2026-11-29, round 2):** equations are drawn in two dimensions, and
nothing the reader leaves out disappears unannounced: dropped sections,
navigation boxes, sidebars, boxes of links, charts, unknown blocks and media
it cannot play each leave a note where they were (§1, §2, §9). Hatnotes and
message boxes are shown; `<pre>`, `<hr>` and paragraph line breaks are kept.
§11 lists what still does not draw exactly. Later the same day, inline
maintenance tags ("[citation needed]") came back as muted superscripts (§2)
and `{{NumBlk}}` equations keep their numbers at the right (§11). After the
fresh-context review: a gallery picture the reader cannot show, and a box
dropped from inside running text, leave a note too (a bracketed aside in
the text); display equations inside quotes and list items get display
layout (§11).

**v7 (2026-11-29, reading languages):** the reader reads fourteen
Wikipedia editions. Each wiki names its trailing sections, its non-article
namespaces, its pointer notes and its navigation boxes in its own words;
§12 lists what is matched per wiki and why. Every note the reader writes
into a page is in that page's language.

- **§1–§4, §7–§8 are code-enforced** (auditable against the cited location).
- **§5–§6 are structurally enforced** — the WebView-era enforcement points
  they replace no longer exist by construction.
- **§9 is excluded by consequence** of the typed document model.
- **§10 records the v1 resolutions** of v3's open decisions.

Source files (all under `tool/src/main/kotlin/dev/tyler/cyclopedia/`):
`pipeline/ArticlePipeline.kt` · `pipeline/DisambigParser.kt` · `pipeline/WikiLinks.kt` ·
`model/ArticleDocument.kt` · `model/Blocks.kt` (`Omissions`) · `model/MathLinear.kt` ·
`model/TableGrid.kt` · `math/MathLayout.kt` · `math/Shapes.kt` ·
`lang/AppendixIds.kt` · `lang/Namespaces.kt` · `lang/Markup.kt` *(v7)*.

---

## 1. Dropped article sections
*Enforced: `ArticlePipeline.dropAppendixSections` → `AppendixIds.forLanguage`
(the table below is its `en` row; other wikis' rows in §12). Removes the
heading container (bare `<h2>` or `div.mw-heading2` wrapper) and all content to
the next h2 boundary; `mw-heading3+` subsections inside are not boundaries.*
**v6:** each dropped section leaves an `ArticlePipeline.OMITTED` marker naming
it, and adjacent ones read as one note in place: "The See also, References
and External links sections aren't shown in this reader."

| Heading id | Section |
|---|---|
| `See_also` | See also |
| `References` | References |
| `External_links` | External links |
| `Further_reading` | Further reading |
| `Citations` | Citations |
| `General_and_cited_sources` | General and cited sources |
| `Works_cited` | Works cited |
| `Notes_and_references`, `References_and_notes` | Combined notes + citations *(v5)* |
| `Notes_and_citations`, `Citations_and_notes` | Combined notes + citations *(v5)* |
| `Notes_and_sources`, `Sources_and_notes` | Combined notes + sources *(v5)* |

**Governing rule** (the last three ids landed in v1.1, joining four of
v1's original five): drop citation and external-link apparatus; **keep**
any id that can name author-written content. `Notes` and `Explanatory_notes` both
render as `ol.references` in the parsed HTML — same markup as a citation
list — so the heading id is the *only* structural signal that distinguishes
author-written explanatory prose from a reference list, and the section
*text* is the only way to confirm it (English `Notes` sections hold prose,
not citations). **Decision (Tyler, 2026-07-30): keep `Notes` and
`Explanatory_notes` out of the appendix ids, as v1 already shipped.** A v1.1
fix-round plan had flagged dropping `Notes` as a bug; reading the fixtures
against that plan showed both ids hold author-written explanatory prose, not
a citation list, so the ruling kept the existing behavior rather than
changing it. Each added id was confirmed against this repo's own fixture
corpus before being added, contents read rather than inferred: `Citations`
(great-wave, 92 `<li>`/43 `<cite>`; fourier short-form refs),
`General_and_cited_sources` (27/27), `Works_cited` (list-presidents, 72/72)
— all apparatus, none prose. Two ids were **removed before release** when
the pre-release review applied this rule to the wild rather than the
fixtures: `Sources`, added in v1.1 on fixture evidence (mary-anning,
23/23), is also a genuine content heading — `Nile#Sources` is the river's
headwaters section, prose and a map; and `Bibliography`, one of v1's
original five, is the works-list section on biographies — George Orwell's
`Bibliography` h2 lists the subject's own books, mid-article, before the
reference apparatus. One fixture where an id happens to be apparatus does
not make the id unambiguous; an ambiguous id stays out, because rendering
apparatus is recoverable noise and deleting content is not.

**v5 (Tyler, 2026-11-28):** the six combined ids above drop. They were
slipping past the filter (e.g. `benjamin-tucker`'s `Citations_and_notes`),
and a combined section is dominated by its citation list; the occasional
explanatory note inside one is the accepted cost. A plain `Notes` heading is
still kept.

**Explicitly KEPT**: `Notes`, `Explanatory_notes`, `Sources`, and
`Bibliography`, plus every article-specific content section.
The id is matched on the `<h2>` itself or a nested `span.mw-headline` (legacy
shape), **after** stripping MediaWiki's repeated-heading `_2`/`_3`… numeric
suffix (`canonicalHeadingId` in `ArticlePipeline`, v1.1) — so a second
`References` section on the same page still drops. No id in the table above
ends in a digit, so this canonicalization cannot cause a false match within
the table itself.

---

## 2. Removed elements — article pipeline
*Enforced: `ArticlePipeline.stripClutter` → `CLUTTER_CLASSES` (+ the
hatnote/message-box/`Inline-Template` carve-outs and `sup.reference` in
`isClutter`; the notes come from `omissionFor`).*

| Class / rule | What it is |
|---|---|
| `mw-editsection` | "[edit]" section links |
| `navbox` | Bottom navigation template boxes — **noted** in place, counted ("3 navigation boxes aren't shown in this reader.") *(v6)* |
| `vertical-navbox` | Vertical navigation boxes — **noted** as a sidebar *(v6)* |
| `metadata` | Maintenance / metadata templates — **except** article message boxes (`ambox`), shown as banners *(v6)* |
| `side-box`, `sistersitebox` (+ other wikis' names, §12) | Sister-project boxes — **noted** as boxes of links *(v6)*; since v7 by their own classes (`LINK_BOX_CLASSES`), whether or not they also carry `metadata` |
| `mw-empty-elt` | Empty placeholder nodes |
| `noprint` | Print-hidden chrome — **except** inline maintenance tags (`Inline-Template`: "[citation needed]", "[dead link]", "[clarification needed]", "[vague]", …), shown unlinked as muted superscripts *(v6)* |
| `toc` | Table of contents (the reader has its own) |
| `sup.reference` | Inline citation markers ("[1]", "[2]") |
| `redirectMsg` | "(Redirected from X)" messages |
| `sidebar` | "Part of a series on…" series sidebars — **noted** with their title ("The sidebar “Part of a series on Pollution” isn't shown in this reader.") *(v6)* |
| `portalbox` | Portal link boxes — **noted** as boxes of links *(v6)* |
| `mw-cite-backlink` | The "^" jump-back caret at the head of every kept note *(v5)* |
| `geo-nondefault`, `geo-multi-punct`, `geo-inline-hidden` | The second, decimal copy of a coordinate that the page's own (dropped) styles hide *(v5)* |

Galleries are no longer removed *(v5 — §10.4)*. Blocks hidden with
`display:none` (a template's widget, such as Pi's "Animated / Static"
switch) are skipped at block level as they already were inline; the older
`div.thumb` markup becomes a figure with its caption *(2026-11-29)*.

**No longer removed (v6):** `hatnote` and `dablink` — every pointer note
("Main article: …", "For other uses, see …", "Not to be confused with …") is
shown as a small italic aside; its links to other articles are tappable since 2026-11-29 (§3), all others stripped (§10.3).

---

## 3. Links & navigation
*Enforced: `ArticlePipeline.stripLinks` — every `<a>` unwrapped to its
children, except inside hatnotes (`keepLinks`, `WikiLinks.target`).*

Removes interactivity from internal article links in the text, external
links, citation backlinks, file/media links. **Exception (2026-11-29, Tyler):**
inside a hatnote or dablink, a link to an existing article becomes an
`lw-link` the reader can tap; links there to other wikis, missing pages,
non-article namespaces and this page's own sections stay plain text. Net
effect: navigation only through the disambiguation chooser and hatnotes.

---

## 4. Image attributes
*Enforced: `ArticlePipeline.fixImages` / `fixImg`. Images are altered, not
excluded.*

- Removed on every `<img>`: `srcset`, `data-srcset`, `style`.
- **KEPT on every `<img>`: `width`, `height`** — v4 REVERSES v3 §4's strip
  (§10.9): the native model needs dimensions for aspect-ratio placeholders.
- `<noscript>`-wrapped `<img>` is promoted (wrapper removed); an empty
  `<noscript>` is dropped.
- `//…` src rewritten to `https://…` — on `<img src>`, `<video poster>` and
  `<source src>` alike (v5).
- `utm_*` tracking parameters stripped from those URLs (v5: thumbnails now
  carry `utm_source`/`utm_campaign`/`utm_content`). Other query parameters
  survive — a Kartographer map URL is built from them.

---

## 5. Style handling (supersedes v3 §5 "CSS-level exclusions")
*Structurally enforced — no CSS exists in this app.*

The parser swallows `<style>` **and `<script>`** elements whole, content
included (`HtmlLexer.RAW_SKIP_TAGS = {script, style}` — the lexer never emits
them, so §6's "no script executes" is also a lex-time guarantee), the
document model carries no style attributes forward, and the renderer draws
every color from `LightThemeTokens`. TemplateStyles, inline colors, `bgcolor`
— the entire "stray color past the dark theme" bug class of the WebView era —
cannot occur by construction (§10.1).

---

## 6. Runtime lockdown (supersedes v3 §6 "WebView lockdown")
*Structurally enforced — there is no WebView, no JavaScript, no URL handling.*

Rendering is native Compose over `ArticleDocument`; no HTML, CSS, or script
ever executes. Network egress is limited to seventeen exact Wikimedia hosts
(four in v5; v7): the fourteen language editions' Wikipedias (the API, one
per reading language), `upload.wikimedia.org` (original files and
audio), `thumb.wikimedia.org` (article thumbnails, where Wikipedia moved them
in 2026) and `maps.wikimedia.org` (static map pictures). Every image request rides one shared OkHttp client
(`WikiHttp` in `data/WikiApi.kt`) whose interceptors assert the allowlist
and set the User-Agent — as an application interceptor (fails before any
connection) and again as a network interceptor, so every redirect hop
OkHttp follows is asserted too, never silently followed off-list. The API
and image call sites additionally call `WikiHosts.assertAllowed` directly
as defense-in-depth. The assertion also refuses non-https URLs and any URL
carrying an explicit port (v1.1); it runs in all build types, not just
debug. Audio streams through the SDK's own player, which has its own HTTP
stack, so `ArticleAudio` asserts the allowlist before any URL reaches it
(v5). Image responses are kept in a 16 MB on-disk HTTP cache
(`filesDir/image-http-cache`) — responses only, never a page, a title or a
history.

---

## 7. Transformed (relocated, not excluded)
*Enforced: `ArticlePipeline.reflowInfobox`.*

- `table.infobox` is moved to **below the first non-blank lead paragraph**
  (direct child of `.mw-parser-output`); no-op when either is absent.
- Extraction (`ArticleDocument.extractInfobox`) then renders it as a native
  card: `<caption>` (or the `infobox-above` row) → title; `tr` with both
  `<th>` and `<td>` → label/value row; a lone `<th>` → section header; a row
  whose largest image is at least 60 px wide (or a `maps.wikimedia.org` map)
  → picture, with its `.infobox-caption` and, for a locator map, the pin
  position from the `.od` overlay. Values keep one line per list item or
  `<br>`, and a middle dot between items of a horizontal list (v5). Other
  rows are dropped.

---

## 8. Disambiguation-page exclusions
*Enforced: `DisambigParser` (`NON_ENTRY_CLASSES`) and `WikiLinks`
(`Namespaces.nonArticle`, `isArticleLink`, shared with the hatnote links). Runs on the RAW tree — disambig pages skip the article
pipeline.*

- Skipped chrome (`NON_ENTRY_CLASSES`): `sistersitebox`, `side-box`, `navbox`
  and the other wikis' navigation boxes (`Markup.NAVBOX_CLASSES`, §12),
  `vertical-navbox`, `toc`, `tocright`, `metadata`, `noprint`, `thumb`,
  `mw-editsection` — both as container children and when searching links
  inside an entry.
- Chrome skipping is enforced during every text extraction too — headings and
  entry descriptions never include chrome text nested inside them (the May
  donor removed chrome globally before parsing; same net behavior).
- **Documented deviation from the donor:** entry-description trimming also
  strips a leading NBSP (U+00A0). The donor's trim set carried a duplicate
  plain space where an NBSP was evidently intended; the port trims the NBSP,
  so `<a>Foo</a>&nbsp;– gloss` yields `gloss`, not `– gloss`.
- An `<li>` is dropped **unless** its first usable `<a>` is an article link.
  A chrome-classed `<li>` is itself skipped.
  Excluded: external interwiki (`a.extiw`), red links (`a.new`), and
  non-article namespaces (`Namespaces.nonArticle`): `File`, `Image`, `Media`,
  `Wikipedia`, `WP`, `Help`, `Category`, `Template`, `Special`, `Portal`,
  `Talk`, `User`, `User_talk`, `Wikipedia_talk`, `Template_talk`,
  `Category_talk`, `MediaWiki`, `MediaWiki_talk`, `Module`, `Draft`,
  `TimedText`, `Event`, `Gadget`, `Gadget_definition` — and any namespace
  ending in `_talk` *(2026-11-29)* — plus, on every other wiki, that wiki's
  own names and aliases for them (§12).

---

## 9. Excluded by consequence of the typed model
*Enforced: `ArticleDocument.from` recognizes a closed block vocabulary;
anything else that would have shown readers something is noted in place
(v6; `hasVisibleContent`, `note`).*

- **Unknown block elements** (e.g. `<aside>`, script-driven widgets): v6 —
  replaced by "Part of the article here isn't shown in this reader." when
  they hold text or media; empty ones (`<link>`, `<meta>`) leave nothing.
  Transparent containers (`div`, `section`, `center`, `main`,
  `article`, `dl`, `dd`) are recursed through in place; text and inline
  elements sitting directly in one gather into a paragraph (v5).
- **Charts** (v6): `<svg>`/`<canvas>` blocks (Wikipedia's Charts extension
  draws SVG) → "A chart isn't shown in this reader." EasyTimeline charts are
  PNGs on `upload.wikimedia.org` and show as figures.
- **Message boxes** (v6): an `ambox` shows as a framed banner — the issue
  and its date, without the "Please help improve…" call to action
  (`hide-when-compact`) or the icon.
- **Preformatted text, rules, line breaks** (v6): `<pre>` keeps its spaces
  and lines in monospace and scrolls sideways; `<hr>` is a rule; a `<br>`
  inside a paragraph or quote is a line break, except inside a `<span>`
  (templates stack sub- and superscripts that way, e.g. Hg₂²⁺).
- **`{{math}}` and `{{mvar}}` text** (v6): set in the same serif face as
  MathML, `mvar` in italics, as Wikipedia shows them.
- **Video** (v5): shown as its poster still with a "Video not shown." note.
  Nothing plays. v6: a video with no poster, an audio file that cannot be
  played, and a figure with no media are each noted in place.
- **Audio** (v5): a Commons recording is a tap-to-play row (the MP3
  transcode when there is one); nothing plays without a tap, and playback
  stops when the article leaves the screen.
- **Interactive maps** (v5): the static map picture Wikipedia already embeds
  is shown, credited "Map data © OpenStreetMap contributors"; its caption's
  "Interactive map" reads "Map". No panning, no tiles.
- **Headings h5/h6**: kept (v5); h6 is told apart from h5 by italics.
- **List nesting**: kept to any depth (v5; visual indent stops growing at
  four levels, depth capped at 64).
- **Inline images inside paragraphs** (flag icons etc.): contribute nothing.
- **`sup`/`sub`**: real superscript/subscript in prose (v5); in plain-text
  places (infobox values, table cells, captions) Unicode script characters
  where every character has one ("km²", "CO₂"), a short lowercase run as-is
  ("1st"), otherwise a caret ("e^(iπ)"). IPA/pronunciation reads as plain
  text (v3 recommendation stands).
- **Equations** (v6): drawn in two dimensions by `MathLayout` (TeX's
  placement rules) in the serif face: fractions, roots, scripts, limits,
  stretched delimiters, accents, braces, matrices, cases, aligned systems,
  enclosures, prescripts. Display equations are centered and shrink to 70%
  before scrolling sideways; inline math stays text when it is flat and is
  one drawn formula in the line when it is stacked. A formula holding
  MathML the layout does not know (`mlongdiv`, `mstack`, `mglyph`),
  `merror`, or a forced line break is replaced **in place** by "Equation not
  shown: it is too complex to display here." (display) or a muted
  "[equation not shown]" (inline). No such formula occurs in the 1,656
  equations of the seven math fixtures. The TeX annotation never reaches the
  page; Wikipedia no longer sends one.
- **The article H1 title**: absent from `action=parse&prop=text` by design;
  shown in the top bar.
- **Citation apparatus**: markers removed (§2) + References dropped (§1);
  `Notes` kept without its inbound markers.
- **Depth caps**: pipeline rebuilds cap at 256 levels, extraction containers
  at 64 — content nested deeper (garbage by definition) is dropped.

---

## 10. v1 resolutions of v3's open decisions (per `docs/03-v1-spec.md` §1)

1. **TemplateStyles / inline colors / `bgcolor`** → structurally moot (§5).
2. **Color-encoded data cells** → **v5: gray shading.** A cell's own
   background color (`style` background / background-color, or `bgcolor`)
   becomes a gray of the same darkness (`TableGrid.shade`); near-white
   neutrals are table chrome and stay unshaded. Glyph substitution is not
   needed.
3. **"Not to be confused" hatnote carve-out** → **v5: implemented** (§2);
   **v6: widened** — every hatnote is shown (Tyler, 2026-11-29); its links to other articles are tappable (§3), all others stripped.
4. **Galleries** → **v5: kept**, as a vertical stack of figures with their
   captions — never a carousel.
5. **Math** → **v6: drawn in two dimensions** (§9, §11). The v5 record
   follows. **v5: superseded again.** Wikipedia now ships native MathML
   with no fallback image and no TeX, so the image question below is moot:
   equations are linearized (§9), and the ones that cannot be are replaced
   by a note in place. A 2D renderer is next round's work. The v4 record
   follows. **Superseded by M6 discovery**: the planned fallback-image path
   is unrenderable in v1 — MediaWiki math fallback images are (a) served from
   `wikimedia.org/api/rest_v1/media/math/render/svg/…`, a **third host** not
   on the §6 two-host allowlist, and (b) actual **SVG**, which
   `BitmapFactory` cannot decode. Outcome: display math (`Block.MathImage`)
   is extracted but **not rendered** (`BlockRenderer` skips it); inline math
   still contributes its `alt` text (LaTeX source) to the paragraph — except
   where a paragraph's entire content is one math span, which is promoted to
   `Block.MathImage` and therefore also drops. The two-host defense claim
   stays intact. **Decision (Tyler, 2026-07-29): v1 ships with display
   equations dropped.** Rendering them is backlog item #1, post-approval —
   but *not* via the `/media/math/render/png/` variant: sampled against this
   repo's own `fourier-transform` hashes (2026-07-31), that path answers
   `200 image/png` but returns SVG bytes for **16 of 42** hashes, which
   `BitmapFactory` cannot decode either. Any backlog path has to
   rasterize the SVG itself.
6. **IPA/pronunciation** → kept as plain text (§9).
7. **Wide tables** → **v5: a real grid** (`Block.Table`, laid out by
   `TableGrid`): columns share one width down the whole table, cells keep
   their row and column spans, a column nothing visible lives in collapses,
   and the table scrolls sideways when it is wider than the screen.
8. **Orphan captions** → superseded natively: `Block.Figure` carries
   dimensions (§4) for placeholder sizing; `Images.load`
   (`ui/render/Images.kt`) returns null on any failure, and `FigureView`
   (`ui/render/BlockRenderer.kt`) drops the whole figure — image and
   caption — on that null, and renders the caption only once the image is
   ready, so no orphan caption exists in any state, transient or settled.

---

## 11. What still does not draw exactly (v6)

Honest limits of the 2D layout, so nobody has to rediscover them:

- **The face is a text serif, not a math font.** Glyphs come from Noto
  Serif (`Typeface.SERIF`) with the phone's per-glyph fallback for the math
  alphabets and arrows; spacing follows TeX, shapes do not match Latin
  Modern exactly. Flat inline math is text, so a `|` is as wide as the
  font sets it.
- **Stretched shapes are drawn, not fonted.** Parentheses, brackets,
  braces, bars, angle brackets, floor/ceiling, slashes, root signs,
  over/underbraces, wide hats and tildes, and labelled arrows (→ ← ↔ ⟶ ⟵ ⟷
  ⇒ ⟹ ⇌ ↦) are stroked; any other stretchy character (⇕, ⟦) is its glyph
  scaled. Other labelled arrows (↪, ⇀) keep their natural width.
- **Table spans are ignored** (`columnspan`/`rowspan` in MathML, from
  `\multicolumn`), and `mlabeledtr` labels sit at the right.
- **No line breaking inside a formula.** Display math shrinks to 70% and
  scrolls; an inline formula wider than the line is scaled to fit. A
  display equation inside a quote or a list item stands on its own line at
  the text's size and follows the same shrink-then-scroll rule.
- **What extraction keeps, the layout draws:** `MathLayout.supports` also
  refuses a fraction or root without its two parts and nesting deeper than
  64 levels, so those become notes at extraction rather than failing on
  screen. Should a draw still fail, the note keeps the equation's number,
  and inline it is the muted "[equation not shown]".
- **Color is gray:** `mathcolor` terms are muted, like every color here.
- **Equation numbers** are kept only where `{{NumBlk}}` sets them: the
  last cell without math becomes the number at the right of the equation,
  parenthesized as the page shows it ("(Eq.1)"), outside the sideways
  scroll. An equation the layout cannot draw keeps its number in its note.
  A number typed into the formula itself (`\tag`, an `mlabeledtr`) sits at
  the right of its row, as above.
- **Silently left out** (chrome, not content, so no note): edit links,
  citation markers, the table of contents (the reader has its own), the
  "(Redirected from …)" line, duplicate coordinates, and small inline icons
  and flags.
- **Readings for screen readers** are the one-line form; a table reads
  token by token.

---

## 12. Other language editions (v7)
*Enforced: `lang/AppendixIds.kt`, `lang/Namespaces.kt`, `lang/Markup.kt`,
and the per-wiki shapes in `ArticlePipeline` (`canonicalHatnote`,
`isGermanDisambigBox`, `disambigLine`, `isClutter`, `LINK_BOX_CLASSES`,
`reflowInfobox`) and `ArticleDocument` (`INFOBOX_V3`). Pinned by
`LanguageMarkupTest` and `LanguageFixtureTest` over pages captured
2026-11-29 (de and fr Albert Einstein, da Paris). Measured by class census
of the same five or six articles on every shipped wiki.*

**Dropped sections, per wiki** (`AppendixIds`; heading ids, matched as in §1):

| Wiki | Ids |
|---|---|
| simple | `Related_pages`, `References`, `Other_websites`, `Further_reading` (not `Sources` — ambiguous, as on en) |
| de | `Einzelnachweise`, `Weblinks`, `Literatur`, `Siehe_auch`, `Quellen`, `Nachweise` |
| fr | `Notes_et_références`, `Voir_aussi`, `Liens_externes`, `Bibliographie`, `Références`, `Annexes`, `Articles_connexes` |
| sv | `Se_även`, `Referenser`, `Externa_länkar`, `Vidare_läsning`, `Källor` |
| nl | `Externe_links`, `Zie_ook`, `Bronnen`, `Referenties`, `Literatuur`, `Bronvermelding` |
| es | `Véase_también`, `Referencias`, `Enlaces_externos`, `Bibliografía` |
| it | `Note`, `Voci_correlate`, `Altri_progetti`, `Collegamenti_esterni`, `Bibliografia` |
| pl | `Zobacz_też`, `Przypisy`, `Linki_zewnętrzne`, `Bibliografia` |
| pt | `Referências`, `Ligações_externas`, `Ver_também`, `Bibliografia` |
| ca | `Referències`, `Enllaços_externs`, `Vegeu_també`, `Bibliografia` |
| id | `Lihat_pula`, `Referensi`, `Pranala_luar`, `Bacaan_lanjutan`, `Daftar_pustaka` |
| fi | `Lähteet`, `Aiheesta_muualla`, `Katso_myös`, `Kirjallisuutta`, `Viitteet` |
| da | `Se_også`, `Eksterne_henvisninger`, `Referencer`, `Litteratur`, `Kilder` |

The rows come from `tool/scripts/harvest-appendix-ids.py` (English seed
headings mapped through `langlinks`, trailing level-2 anchors counted over
eight articles, entries on at least three kept) plus hand-added variants.
They also drop each wiki's literature or bibliography section, which on
these wikis is a reading list; English keeps `Bibliography` (§1) because
on English biographies it lists the subject's own works. Italian `Note` is
the citation list, unlike English `Notes`. The table is incomplete by
construction: an unmatched heading renders its section, so a gap shows
apparatus and never deletes content. The `nl` and `da` rows came from a
thinner harvest and deserve a deeper one.

**Non-article namespaces** (`Namespaces.nonArticle`): the English set of §8
plus each wiki's own names and aliases, from `siteinfo`
(`tool/scripts/harvest-namespaces.py`). An href's namespace is
percent-decoded before the lookup, because MediaWiki writes non-ASCII names
encoded (`/wiki/Cat%C3%A9gorie:…`); until the review caught it, 84 accented
names (fr `Catégorie`, pt `Usuário`, …) never matched. **Known gap:** Spanish Wikipedia
keeps its lists in the `Anexo:` namespace, so a pointer note to an
`Anexo:` page stays plain text, and search (main namespace only) does not
find those lists.

**Pointer notes** (shown, article links tappable, §3). Every wiki's
`hatnote`, `dablink` and the older `rellink`, plus each wiki's own classes
(`Markup.hatnoteClasses`): de `hauptartikel`, `sieheauch`,
`vorlage-weiterleitungshinweis`; fi `article-about-box`; pl `disambig`,
`mainarticle`, `relarticle`; da `detail`. Three notes are recognized by
shape: de's "Der Titel dieses Artikels ist mehrdeutig" box
(`hintergrundfarbe1` holding a `role="navigation"` div — the seal and the
spoken-article box share its classes but not that div), da's indented
"For alternative betydninger" line (a `dl` whose single `dd` opens with the
disambiguation icon), and fr's "Article détaillé" banner
(`bandeau-section bandeau-niveau-information`). Each is rewritten to a
`div.hatnote` before any other rule sees it, in the sequential and the
fused pass alike.

**Navigation boxes**, noted like an English `navbox` (`Markup.NAVBOX_CLASSES`):
`navileiste` (de), `navigatie` (nl), `navbox-container` (fr), and on fi only
`NavFrame` (`Markup.navboxClasses`) — elsewhere `NavFrame` is the old generic
collapsible frame, which can hold content, so it renders. The chooser skips
every wiki's navigation boxes, `NavFrame` included.

**Boxes of links**, noted like a sister-project box (`LINK_BOX_CLASSES`):
`sisterproject` (de), `interProject`, `interProject-groot`,
`interProjectTemplate` (nl).

**Chrome dropped without a note**, checked before the pointer-note rule
because some of it carries a pointer-note class (`Markup.CHROME_CLASSES`):
fr's "Vous lisez un article de qualité" label (`bandeau-entete-label`), es's
authority-control box (`mw-authority-control`), and de's authority control
(`normdaten-*`, by prefix). The edit link after an excerpt's "This section
is an excerpt from …" line (`mw-editsection-like`, met as es's "[editar]")
is dropped on every wiki.

**Bracket superscripts:** fr wraps each citation marker as
`<sup>[</sup><sup class="reference">…</sup><sup>]</sup>`; a `sup` holding
only a bracket is dropped with the reference, so no stray "[]" is left.

**fr's infobox** (`div.infobox_v3`) is moved after the lead like
`table.infobox` and drawn as a card: its title (`entete`), its pictures
with their legends, and the rows of each inner table, a visible table
caption becoming a section header.

**Notes in the page's language.** Every note the reader writes — dropped
sections ("Der Abschnitt „Einzelnachweise“ wird hier nicht angezeigt."),
navigation boxes, equations, recordings, map markers — and every screen's
copy and errors are in the reading language (`lang/Strings.kt`), with that
language's plural forms (Polish has three), list joining and quotation
marks. Section names are quoted on every wiki except en and simple, where
they read as names. The translations are machine-made, checked against
Wikipedia's own interface messages where one exists, and await review by
native speakers.

---

## Audit checklist

Cross-check this doc against code from the repo root:

```sh
grep -nE "AppendixIds|CLUTTER_CLASSES|LINK_BOX_CLASSES|omissionFor|ambox|Inline-Template|utm_|reference|isBracketSup" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/pipeline/ArticlePipeline.kt
grep -nE "NON_ENTRY_CLASSES|isArticleLink" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/pipeline/DisambigParser.kt
grep -nE "nonArticle|_talk|fun target" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/pipeline/WikiLinks.kt
grep -nE "keepLinks|isHatnote|canonicalHatnote|isGermanDisambigBox|disambigLine|LINK" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/pipeline/ArticlePipeline.kt
grep -nE "LOCAL_HATNOTES|NAVBOX_CLASSES|LOCAL_NAVBOXES|CHROME_CLASS" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/lang/Markup.kt
grep -nE "^        \"[a-z]+\" to setOf" tool/src/main/kotlin/dev/tyler/cyclopedia/lang/AppendixIds.kt
grep -nE "KNOWN|NOTATIONS" tool/src/main/kotlin/dev/tyler/cyclopedia/math/MathLayout.kt
grep -nE "TRANSPARENT_CONTAINERS|INLINE_ELEMENTS|MAX_DEPTH|MIN_MEDIA_PX|OmissionKind|BANNER_SKIP|INFOBOX_V3" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/model/ArticleDocument.kt
grep -n "ALLOWED" tool/src/main/kotlin/dev/tyler/cyclopedia/data/WikiApi.kt
grep -n "RAW_SKIP_TAGS" \
  tool/src/main/kotlin/dev/tyler/cyclopedia/parser/HtmlLexer.kt
```

Every selector / id / namespace / class in §1–§8 and §12 of this doc must appear in
the matching source location, and vice versa. If they don't agree, one of
them is wrong — fix the disagreement before adding any new exclusion.
