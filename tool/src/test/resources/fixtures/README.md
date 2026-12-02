# Test fixtures — Wikipedia API harvests

The article text in these fixtures is licensed under the
[Creative Commons Attribution-ShareAlike 4.0 License (CC BY-SA 4.0)](https://creativecommons.org/licenses/by-sa/4.0/),
content © Wikipedia contributors. All fixtures are unmodified test data captured verbatim from the
live English Wikipedia API (`https://en.wikipedia.org/w/api.php`) on 2026-11-28 (first harvested
2026-07-28; recaptured by `tool/scripts/harvest-fixtures.py` after Wikipedia moved article
images to `thumb.wikimedia.org` and equations to native MathML): the `api/` files
are complete raw JSON responses, and the `articles/` files are the untouched HTML string extracted
from the `.parse.text` field of an `action=parse` response. The API JSON envelope itself
(`batchcomplete`, `query`, `parse` wrappers, search metadata, page props) is not article content;
the CC BY-SA licensing applies to the article text and rendered HTML bodies contributed by
Wikipedia editors.

Requests were made with `format=json&formatversion=2`, `redirects=1` where noted, and the
User-Agent `LightWiki-fixture-harvest/0.2 (+https://github.com/tyleryancey/light-wiki)`.

## api/ — raw API response envelopes

| Fixture | Article title | Source URL | API request URL | Retrieved |
|---|---|---|---|---|
| `api/search-mercury.json` | (search results for "mercury") | https://en.wikipedia.org/wiki/Special:Search?search=mercury | https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=mercury&srlimit=20&format=json&formatversion=2 | 2026-11-28 |
| `api/pageprops-mercury.json` | Mercury (disambiguation flag present) | https://en.wikipedia.org/wiki/Mercury | https://en.wikipedia.org/w/api.php?action=query&prop=pageprops&ppprop=disambiguation&redirects=1&titles=Mercury&format=json&formatversion=2 | 2026-11-28 |
| `api/pageprops-mercury-element.json` | Mercury (element) (no disambiguation flag) | https://en.wikipedia.org/wiki/Mercury_(element) | https://en.wikipedia.org/w/api.php?action=query&prop=pageprops&ppprop=disambiguation&redirects=1&titles=Mercury%20(element)&format=json&formatversion=2 | 2026-11-28 |
| `api/parse-stub.json` | Vestmanna (full parse envelope, short-stub article) | https://en.wikipedia.org/wiki/Vestmanna | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Vestmanna&format=json&formatversion=2 | 2026-11-28 |

## articles/ — HTML bodies (`.parse.text` extracted with `jq -r '.parse.text'`)

| Fixture | Article title | Source URL | API request URL | Retrieved |
|---|---|---|---|---|
| `articles/mercury-element.html` | Mercury (element) | https://en.wikipedia.org/wiki/Mercury_(element) | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Mercury%20(element)&format=json&formatversion=2 | 2026-11-28 |
| `articles/mercury-disambiguation.html` | Mercury (resolved from "Mercury (disambiguation)" via redirect) | https://en.wikipedia.org/wiki/Mercury | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Mercury%20(disambiguation)&format=json&formatversion=2 | 2026-11-28 |
| `articles/marie-curie.html` | Marie Curie | https://en.wikipedia.org/wiki/Marie_Curie | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Marie%20Curie&format=json&formatversion=2 | 2026-11-28 |
| `articles/fourier-transform.html` | Fourier transform | https://en.wikipedia.org/wiki/Fourier_transform | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Fourier%20transform&format=json&formatversion=2 | 2026-11-28 |
| `articles/list-countries-population-un.html` | List of countries and dependencies by population (United Nations) (resolved from "List of countries by population (United Nations)" via redirect) | https://en.wikipedia.org/wiki/List_of_countries_and_dependencies_by_population_(United_Nations) | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=List%20of%20countries%20by%20population%20(United%20Nations)&format=json&formatversion=2 | 2026-11-28 |
| `articles/list-presidents-us.html` | List of presidents of the United States | https://en.wikipedia.org/wiki/List_of_presidents_of_the_United_States | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=List%20of%20presidents%20of%20the%20United%20States&format=json&formatversion=2 | 2026-11-28 |
| `articles/vestmanna.html` | Vestmanna (short-stub article) | https://en.wikipedia.org/wiki/Vestmanna | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Vestmanna&format=json&formatversion=2 | 2026-11-28 |
| `articles/gettysburg-address.html` | Gettysburg Address (blockquote-heavy) | https://en.wikipedia.org/wiki/Gettysburg_Address | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Gettysburg%20Address&format=json&formatversion=2 | 2026-11-28 |
| `articles/great-wave-kanagawa.html` | The Great Wave off Kanagawa (image/caption-rich) | https://en.wikipedia.org/wiki/The_Great_Wave_off_Kanagawa | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=The%20Great%20Wave%20off%20Kanagawa&format=json&formatversion=2 | 2026-11-28 |
| `articles/outline-of-chemistry.html` | Outline of chemistry (nested-list-heavy) | https://en.wikipedia.org/wiki/Outline_of_chemistry | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Outline%20of%20chemistry&format=json&formatversion=2 | 2026-11-28 |
| `articles/mary-anning.html` | Mary Anning (plain mid-length biography) | https://en.wikipedia.org/wiki/Mary_Anning | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Mary%20Anning&format=json&formatversion=2 | 2026-11-28 |
| `articles/caffeine.html` | Caffeine (science article, chembox/drugbox infobox variant) | https://en.wikipedia.org/wiki/Caffeine | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Caffeine&format=json&formatversion=2 | 2026-11-28 |
| `articles/quadratic-formula.html` | Quadratic formula (native MathML, inline and display) | https://en.wikipedia.org/wiki/Quadratic_formula | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Quadratic%20formula&format=json&formatversion=2 | 2026-11-28 |
| `articles/golden-gate-bridge.html` | Golden Gate Bridge (gallery, video, audio, Kartographer map, hatnotes) | https://en.wikipedia.org/wiki/Golden_Gate_Bridge | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Golden%20Gate%20Bridge&format=json&formatversion=2 | 2026-11-28 |
| `articles/fur-elise.html` | Für Elise (audio clips) | https://en.wikipedia.org/wiki/Für_Elise | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Für%20Elise&format=json&formatversion=2 | 2026-11-28 |
| `articles/benjamin-tucker.html` | Benjamin Tucker (composite "Citations and notes" appendix heading) | https://en.wikipedia.org/wiki/Benjamin_Tucker | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Benjamin%20Tucker&format=json&formatversion=2 | 2026-11-28 |
| `articles/matrix-mathematics.html` | Matrix (mathematics) (matrices, stretched brackets; harvested 2026-11-29 for the 2D math layout) | https://en.wikipedia.org/wiki/Matrix_(mathematics) | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Matrix%20(mathematics)&format=json&formatversion=2 | 2026-11-29 |
| `articles/absolute-value.html` | Absolute value (cases; harvested 2026-11-29 for the 2D math layout) | https://en.wikipedia.org/wiki/Absolute_value | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Absolute%20value&format=json&formatversion=2 | 2026-11-29 |
| `articles/system-of-linear-equations.html` | System of linear equations (aligned systems; harvested 2026-11-29 for the 2D math layout) | https://en.wikipedia.org/wiki/System_of_linear_equations | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=System%20of%20linear%20equations&format=json&formatversion=2 | 2026-11-29 |
| `articles/stokes-theorem.html` | Stokes' theorem (integrals with limits, accents, braces; harvested 2026-11-29 for the 2D math layout) | https://en.wikipedia.org/wiki/Stokes%27_theorem | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Stokes%27%20theorem&format=json&formatversion=2 | 2026-11-29 |
| `articles/actuarial-notation.html` | Actuarial notation (prescripts, overlines; harvested 2026-11-29 for the 2D math layout) | https://en.wikipedia.org/wiki/Actuarial_notation | https://en.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Actuarial%20notation&format=json&formatversion=2 | 2026-11-29 |

## articles/ — other language editions

Captured verbatim the same way from each edition's own API on 2026-11-29, with the User-Agent
`Cyclopedia/0.1 (+https://github.com/tyleryancey/light-cyclopedia; markup survey)`, for the
reading-language gates (`LanguageFixtureTest`). Same license: CC BY-SA 4.0, content © the
contributors to each Wikipedia edition.

| Fixture | Article title | Source URL | API request URL | Retrieved |
|---|---|---|---|---|
| `articles/de-albert-einstein.html` | Albert Einstein (German: redirect hint, main-article and see-also notes, Normdaten) | https://de.wikipedia.org/wiki/Albert_Einstein | https://de.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Albert%20Einstein&format=json&formatversion=2 | 2026-11-29 |
| `articles/fr-albert-einstein.html` | Albert Einstein (French: div infobox, "Article détaillé" banners, quality label) | https://fr.wikipedia.org/wiki/Albert_Einstein | https://fr.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Albert%20Einstein&format=json&formatversion=2 | 2026-11-29 |
| `articles/da-paris.html` | Paris (Danish: indented disambiguation line, "Hovedartikel" notes) | https://da.wikipedia.org/wiki/Paris | https://da.wikipedia.org/w/api.php?action=parse&prop=text&redirects=1&page=Paris&format=json&formatversion=2 | 2026-11-29 |
