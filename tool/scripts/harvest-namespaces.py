#!/usr/bin/env python3
"""Harvest per-language non-article namespace names for DisambigParser (not run in CI).

Usage: python3 tool/scripts/harvest-namespaces.py [out.json]

Task 8 needs `Namespaces.nonArticle` per language ("File" is "Datei" on de,
"Portail" on fr) so the disambiguation chooser recognises a localized
namespace prefix as chrome, not an entry. A hand-authored draft of this
table, measured against live siteinfo on 2026-07-30, was missing 17-31 real
namespace names per language -- not just talk namespaces but content-adjacent
ones a disambiguation page genuinely links (Portail, Portale, Anexo,
Wikiproyecto). This must be generated, not guessed, and re-run after any
MediaWiki drift.

Method: one action=query&meta=siteinfo&siprop=namespaces|namespacealiases
call per language -- both siprops combined in a single request, which halves
the count from a naive two-call-per-language plan (14 requests for the
fourteen WikiLanguage.ALL codes, not ~28). Collects every namespace `name`
(id != 0) and every alias's `alias` text (id != 0) -- id 0 is the article
namespace and must never be excluded. Spaces are normalised to underscores,
matching the form that appears in /wiki/ hrefs. The English `canonical`
field is deliberately NOT collected here: it duplicates Namespaces.CANONICAL
in the Kotlin object, which already carries the English-everywhere aliases.

Polite by construction: sequential, 2s+ between calls, backs off on
HTTP 429 / transient error. Progress is written to the output JSON after
every language, so a rate-limit partway through does not lose prior work.
"""
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

UA = {"User-Agent": "Cyclopedia/0.1 (+https://github.com/tyleryancey/light-cyclopedia; namespace harvest)"}

# WikiLanguage.ALL's fourteen codes.
LANGS = ["en", "simple", "de", "fr", "sv", "nl", "es", "it", "pl", "pt", "ca", "id", "fi", "da"]

PAUSE = 2.0


def api(host, params):
    url = f"https://{host}/w/api.php?" + urllib.parse.urlencode(params)
    request = urllib.request.Request(url, headers=UA)
    for attempt in range(5):
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                return json.loads(response.read().decode())
        except urllib.error.HTTPError as exc:
            wait = 30 * (attempt + 1) if exc.code == 429 else 8 * (attempt + 1)
            print(f"  {host}: HTTP {exc.code}, retry {attempt + 1} in {wait}s", file=sys.stderr)
            time.sleep(wait)
        except Exception as exc:  # noqa: BLE001 - a harvest script, not production
            print(f"  {host}: {exc}, retry {attempt + 1}", file=sys.stderr)
            time.sleep(8 * (attempt + 1))
    return None


def harvest_language(code):
    """Non-article namespace names + aliases for one wiki, spaces -> underscores."""
    host = f"{code}.wikipedia.org"
    data = api(host, {
        "action": "query", "meta": "siteinfo",
        "siprop": "namespaces|namespacealiases",
        "format": "json", "formatversion": "2",
    })
    if not data or "query" not in data:
        print(f"{code:7s} NO DATA", file=sys.stderr)
        return set()

    names = set()
    for ns in data["query"]["namespaces"].values():
        if ns["id"] == 0:
            continue
        name = ns.get("name")
        if name:
            names.add(name.replace(" ", "_"))

    for alias in data["query"].get("namespacealiases", []):
        if alias["id"] == 0:
            continue
        names.add(alias["alias"].replace(" ", "_"))

    return names


def write_progress(destination, harvested):
    with open(destination, "w", encoding="utf-8") as handle:
        json.dump(
            {code: sorted(names) for code, names in harvested.items()},
            handle, ensure_ascii=False, indent=1,
        )


def main():
    destination = sys.argv[1] if len(sys.argv) > 1 else "/tmp/namespace-harvest.json"
    harvested = {}
    for code in LANGS:
        harvested[code] = harvest_language(code)
        print(f"{code:7s} {len(harvested[code])} names")
        write_progress(destination, harvested)  # after every language: a 429 loses no prior work
        time.sleep(PAUSE)

    print(f"\nwrote {destination}\n")

    # Kotlin mapOf(...) block, ready to paste into Namespaces.kt's LOCALIZED.
    # en/simple are covered by CANONICAL and add nothing worth pasting.
    print("private val LOCALIZED: Map<String, Set<String>> = mapOf(")
    for code in LANGS:
        if code in ("en", "simple"):
            continue
        quoted = ", ".join(f'"{n}"' for n in sorted(harvested[code]))
        print(f'    "{code}" to setOf({quoted}),')
    print(")")


if __name__ == "__main__":
    sys.exit(main())
