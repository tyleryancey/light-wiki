#!/usr/bin/env python3
"""Recapture the test fixtures verbatim from the live English Wikipedia API.

Run from the repo root:  python3 tool/scripts/harvest-fixtures.py [slug ...]
Not run in CI. Writes tool/src/test/resources/fixtures/{api,articles}/ and
prints a per-file summary (bytes, image hosts, <math> count) so a reviewer
can see what drifted. Re-run whenever Wikipedia's HTML changes shape — the
fixture suite only ever pins the markup it was captured from.
"""
import collections
import json
import pathlib
import re
import sys
import time
import urllib.parse
import urllib.request

API = "https://en.wikipedia.org/w/api.php"
UA = "Cyclopedia-fixture-harvest/0.2 (+https://github.com/tyleryancey/light-cyclopedia)"
ROOT = pathlib.Path(__file__).resolve().parents[1] / "src/test/resources/fixtures"

# (file slug, article title) — parse output, the .parse.text field verbatim.
ARTICLES = [
    ("mercury-element", "Mercury (element)"),
    ("mercury-disambiguation", "Mercury (disambiguation)"),
    ("marie-curie", "Marie Curie"),
    ("fourier-transform", "Fourier transform"),
    ("list-countries-population-un", "List of countries by population (United Nations)"),
    ("list-presidents-us", "List of presidents of the United States"),
    ("vestmanna", "Vestmanna"),
    ("gettysburg-address", "Gettysburg Address"),
    ("great-wave-kanagawa", "The Great Wave off Kanagawa"),
    ("outline-of-chemistry", "Outline of chemistry"),
    ("mary-anning", "Mary Anning"),
    ("caffeine", "Caffeine"),
    # Added 2026-11-28 for the v1 refresh.
    ("quadratic-formula", "Quadratic formula"),          # native MathML, inline + display
    ("golden-gate-bridge", "Golden Gate Bridge"),        # gallery, video, audio, mapframe, hatnotes
    ("fur-elise", "Für Elise"),                          # audio
    # Added 2026-11-29 for the 2D math renderer.
    ("matrix-mathematics", "Matrix (mathematics)"),      # matrices, stretchy brackets
    ("absolute-value", "Absolute value"),                # cases
    ("system-of-linear-equations", "System of linear equations"),  # aligned systems
    ("stokes-theorem", "Stokes' theorem"),               # integrals with limits, accents
    ("actuarial-notation", "Actuarial notation"),        # prescripts as empty-base subscripts
    ("benjamin-tucker", "Benjamin Tucker"),              # composite "Citations and notes" heading
]

# (file name, query params) — complete raw JSON envelopes.
API_FILES = [
    ("search-mercury.json", dict(action="query", list="search", srsearch="mercury", srlimit=20)),
    ("pageprops-mercury.json", dict(action="query", prop="pageprops", ppprop="disambiguation", redirects=1, titles="Mercury")),
    ("pageprops-mercury-element.json", dict(action="query", prop="pageprops", ppprop="disambiguation", redirects=1, titles="Mercury (element)")),
    ("parse-stub.json", dict(action="parse", prop="text", redirects=1, page="Vestmanna")),
]


def get(params):
    params = dict(params, format="json", formatversion=2)
    req = urllib.request.Request(API + "?" + urllib.parse.urlencode(params), headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read().decode("utf-8")


def summary(html):
    srcs = re.findall(r'<(?:img|source)[^>]+src="([^"]+)"', html)
    hosts = collections.Counter(re.sub(r"^(https?:)?//([^/]+)/.*", r"\2", s) for s in srcs)
    maths = len(re.findall(r"<math\b", html))
    return f"{len(html):>9} B  math={maths:<4} hosts={dict(hosts)}"


def main(only):
    (ROOT / "api").mkdir(parents=True, exist_ok=True)
    (ROOT / "articles").mkdir(parents=True, exist_ok=True)
    for name, params in API_FILES:
        if only and name not in only:
            continue
        body = get(params)
        (ROOT / "api" / name).write_text(body, encoding="utf-8")
        print(f"api/{name:34s} {len(body):>9} B")
        time.sleep(1)
    for slug, title in ARTICLES:
        if only and slug not in only:
            continue
        html = json.loads(get(dict(action="parse", prop="text", redirects=1, page=title)))["parse"]["text"]
        (ROOT / "articles" / f"{slug}.html").write_text(html, encoding="utf-8")
        print(f"articles/{slug + '.html':34s} {summary(html)}")
        time.sleep(1)


if __name__ == "__main__":
    main(set(sys.argv[1:]))
