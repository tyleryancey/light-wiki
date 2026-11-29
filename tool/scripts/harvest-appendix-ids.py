#!/usr/bin/env python3
"""Harvest per-language appendix heading ids for ArticlePipeline (not run in CI).

Usage: python3 tool/scripts/harvest-appendix-ids.py [out.json]

Backlog item 9 needs `APPENDIX_IDS` per language ("References" is
"Einzelnachweise" on de, "Przypisy" on pl). The table must be derived from
what the wikis actually emit, not hand-guessed, and must stay re-runnable
against future MediaWiki drift — same reasoning as fetch-math-corpus.py.

Method: map a fixed English seed set across languages via `prop=langlinks`
(one call per seed), then pull each article's section list through
`action=parse&prop=sections` — a far smaller response than prop=text — and
count the trailing level-2 anchors. Real appendix headings dominate by
frequency; article-specific sections appear once.

Findings from the 2026-07-30 run are recorded in
docs/superpowers/specs/2026-07-30-languages-and-search-shortcut-design.md §4.1
(notably: MediaWiki suffixes repeated ids with `_2`).

The governing rule for what belongs in the shipped drop set: drop
citation/bibliography/external-link sections, KEEP explanatory-note
sections. The two render identically (both `{{efn}}` notes and
`{{reflist}}` citations produce `ol.references`), so frequency alone
cannot tell them apart — read what the section actually contains. `Notes`/
`Footnotes` are a deliberate KEEP (Tyler ruling, round 3 task 1): English
`Notes` sections hold author-written explanatory prose, not bibliography
(see `rendering-exclusions.md` §1).

Polite by construction: sequential, 3 s between calls, backs off on error.
"""
import collections
import json
import os
import sys
import time
import urllib.parse
import urllib.request

UA = {"User-Agent": "Cyclopedia/0.1 (+https://github.com/tyleryancey/light-cyclopedia; appendix harvest)"}

# The shipped slate minus `en`, which is the seed wiki.
LANGS = ["de", "fr", "es", "it", "nl", "pl", "pt", "sv", "ca", "id", "fi", "da", "simple"]

# Diverse enough that no single subject area's section conventions dominate:
# an element, a country, a science topic, an art form, a person, a commodity,
# an artefact, a natural phenomenon.
SEEDS = [
    "Mercury (element)", "Germany", "Photosynthesis", "Jazz",
    "Albert Einstein", "Coffee", "Bicycle", "Volcano",
]

TAIL_SECTIONS = 5  # how many trailing level-2 sections count as candidate appendix
PAUSE = 3.0


def api(host, params):
    url = f"https://{host}/w/api.php?" + urllib.parse.urlencode(params)
    request = urllib.request.Request(url, headers=UA)
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.loads(response.read().decode())
        except Exception as exc:  # noqa: BLE001 - a harvest script, not production
            print(f"  retry {attempt + 1}: {exc}", file=sys.stderr)
            time.sleep(8 * (attempt + 1))
    return None


def seed_titles():
    """seed -> {lang: localized title}, via en.wikipedia langlinks."""
    titles = collections.defaultdict(dict)
    for seed in SEEDS:
        data = api("en.wikipedia.org", {
            "action": "query", "prop": "langlinks", "titles": seed, "lllimit": "500",
            "redirects": "1", "format": "json", "formatversion": "2",
        })
        time.sleep(PAUSE)
        if not data:
            continue
        page = data["query"]["pages"][0]
        titles["en"][seed] = page.get("title", seed)
        for link in page.get("langlinks") or []:
            if link["lang"] in LANGS:
                titles[link["lang"]][seed] = link["title"]
    return titles


def trailing_anchors(titles):
    """lang -> Counter(anchor) over the last TAIL_SECTIONS level-2 sections."""
    tail = collections.defaultdict(collections.Counter)
    sampled = collections.Counter()
    for lang in ["en"] + LANGS:
        for title in titles.get(lang, {}).values():
            data = api(f"{lang}.wikipedia.org", {
                "action": "parse", "prop": "sections", "page": title,
                "redirects": "1", "format": "json", "formatversion": "2",
            })
            time.sleep(PAUSE)
            if not data or "parse" not in data:
                continue
            level2 = [s for s in data["parse"]["sections"] if str(s.get("level")) == "2"]
            if not level2:
                continue
            sampled[lang] += 1
            for section in level2[-TAIL_SECTIONS:]:
                tail[lang][section["anchor"]] += 1
    return tail, sampled


def main():
    titles = seed_titles()
    tail, sampled = trailing_anchors(titles)

    destination = sys.argv[1] if len(sys.argv) > 1 else "appendix-harvest.json"
    with open(destination, "w", encoding="utf-8") as handle:
        json.dump({
            "titles": dict(titles),
            "sampled": dict(sampled),
            "tail": {lang: dict(counter) for lang, counter in tail.items()},
        }, handle, ensure_ascii=False, indent=1)
    print(f"wrote {destination}\n")

    for lang in ["en"] + LANGS:
        counter = tail.get(lang)
        if not counter:
            print(f"{lang:7s} NO DATA")
            continue
        # Frequency is the signal: an anchor on most sampled articles is an
        # appendix convention; a one-off is that article's own last section.
        strong = [a for a, n in counter.most_common() if n >= 3]
        print(f"{lang:7s} ({sampled[lang]} articles) {' · '.join(strong)}")


if __name__ == "__main__":
    sys.exit(main())
