"""Draws data/chart-{light,dark}.svg from data/results-other-tools.md: real typos found, and unrelated results shown."""
NAMES = {"NGramTokenizer, 2 letters": "2-letter pieces", "NGramTokenizer, 3 letters": "3-letter pieces", "KhmerBigramFilter + KhmerQuery": "Syllable pairs + typo rules",
         "KhmerBigramFilter": "Syllable pairs", "Meilisearch splitter (charabia)": "Meilisearch's word splitter", "ICU + Wikimedia reordering": "ICU + Wikimedia's reordering",
         "ICU": "ICU, Lucene's Khmer option"}
GROUPS = [("Used in search engines", ["NGramTokenizer, 2 letters", "NGramTokenizer, 3 letters", "Meilisearch splitter (charabia)", "ICU + Wikimedia reordering", "ICU", "Lucene default"]),
          ("This project", ["KhmerBigramFilter + KhmerQuery", "KhmerBigramFilter"]),
          ("General word splitters, not made for typos", ["khmer-tokenizer-core", "khmer_segmenter", "khmerns (neural)", "chamkho", "khmer-nltk", "khmercut"])]
rows = []
for l in open("data/results-other-tools.md", encoding="utf8"):
    c = [x.strip() for x in l.strip().strip("|").split("|")]
    if c[1] == "real typo": rows.append((c[0], float(c[3].rstrip("%")), float(c[5])))
assert sorted(r[0] for r in rows) == sorted(n for _, g in GROUPS for n in g)
lines = [x for title, g in GROUPS for x in [title] + sorted((r for r in rows if r[0] in g), key=lambda r: -r[1])]
whole = lambda x: int(x + 0.5)
W, TOP, STEP, BAR, X1, X2, LEN = 880, 172, 32, 14, 262, 598, 200
GAP = 14
H = TOP + STEP * len(lines) + GAP * (len(GROUPS) - 1) + 14
def bar(x, y, w, fill):
    if w <= 0: return ""
    r = min(4, w)
    return f'<path d="M{x} {y}h{w-r:.1f}q{r} 0 {r} {r}v{BAR-2*r}q0 {r} -{r} {r}h-{w-r:.1f}z" fill="{fill}"/>'
for mode, bg, ink, soft, track, ours, other in (("light", "#ffffff", "#191919", "#666666", "#f1f1f1", "#257de0", "#a8a8a8"), ("dark", "#191919", "#efefef", "#9c9c9c", "#282828", "#338ced", "#6e6e6e")):
    t = lambda x, y, s, c=ink, z=14, w=400: f'<text x="{x}" y="{y}" fill="{c}" font-size="{z}" font-weight="{w}">{s}</text>'
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" font-family="system-ui,-apple-system,Segoe UI,Helvetica,Arial,sans-serif"><title>If you misspell a Khmer word, can search still find it?</title><rect width="{W}" height="{H}" rx="12" fill="{bg}"/>',
         t(28, 44, "If you misspell a Khmer word, can search still find it?", z=22, w=600),
         t(28, 72, "At least 75 people typed សំលេង when they wanted សំឡេង (voice). We searched 447 real misspellings like that.", soft),
         t(X1, 124, "Finds the right word", z=15, w=600), t(X1, 144, "times out of 100 (more is better)", soft, 13),
         t(X2, 124, "Shows unrelated results", z=15, w=600), t(X2, 144, "out of the 10 results (fewer is better)", soft, 13)]
    y = TOP - STEP
    for i, l in enumerate(lines):
        y += STEP
        if isinstance(l, str):
            y += GAP if i else 0
            o.append(t(28, y + 12, l, soft, 13, 600)); continue
        n, f, u = l; mine = n.startswith("KhmerBigram"); c = ours if mine else other; w = 600 if mine else 400
        o += [t(28, y + 12, NAMES.get(n, n), w=w), bar(X1, y, LEN, track), bar(X1, y, f / 100 * LEN, c), t(X1 + LEN + 12, y + 12, whole(f), w=w),
              bar(X2, y, LEN, track), bar(X2, y, u / 10 * LEN, c), t(X2 + LEN + 12, y + 12, whole(u) if f else "0*", w=w)]
    o += ["</svg>"]
    open(f"data/chart-{mode}.svg", "w", encoding="utf8").write("\n".join(o).replace("</svg>", "") + "</svg>\n")
