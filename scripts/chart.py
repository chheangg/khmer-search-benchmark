"""Draws data/chart-{light,dark}.svg from data/results-other-tools.md: real typos found, and unrelated results shown."""
rows = []
for l in open("data/results-other-tools.md", encoding="utf8"):
    c = [x.strip() for x in l.strip().strip("|").split("|")]
    if c[1] == "real typo": rows.append((c[0], float(c[3].rstrip("%")), float(c[5])))
rows.sort(key=lambda r: -r[1])
W, TOP, STEP, BAR = 920, 112, 30, 16
X1, X2, W1, W2 = 260, 620, 270, 240
H = TOP + STEP * len(rows) + 40
def bar(x, y, w, fill):
    if w <= 0: return ""
    r = min(4, w)
    return f'<path d="M{x} {y}h{w-r:.1f}q{r} 0 {r} {r}v{BAR-2*r}q0 {r} -{r} {r}h-{w-r:.1f}z" fill="{fill}"/>'
for mode, bg, ink, soft, axis, ours, other in (("light", "#ffffff", "#191919", "#666666", "#c2c2c2", "#257de0", "#c2c2c2"), ("dark", "#191919", "#efefef", "#9c9c9c", "#474747", "#338ced", "#5c5c5c")):
    t = lambda x, y, s, c=ink, z=13, w=400, a="start": f'<text x="{x}" y="{y}" fill="{c}" font-size="{z}" font-weight="{w}" text-anchor="{a}">{s}</text>'
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" role="img" font-family="system-ui,-apple-system,Segoe UI,Helvetica,Arial,sans-serif"><title>Real Khmer typos: how often each method finds the right word, and how many unrelated results it shows</title><rect width="{W}" height="{H}" fill="{bg}"/>',
         t(24, 34, "Searching with a real Khmer typo", z=18, w=600), t(24, 56, "447 misspellings people made. Blue: this project.", soft),
         t(X1, 92, "Right word in the top 10 (more is better)", soft), t(X2, 92, "Unrelated results per search (less is better)", soft)]
    for i, (n, f, u) in enumerate(rows):
        y = TOP + i * STEP; mine = n.startswith("KhmerBigram"); c = ours if mine else other
        o += [t(X1 - 12, y + 13, n, w=600 if mine else 400, a="end"), bar(X1, y, f / 100 * W1, c), t(X1 + f / 100 * W1 + 6, y + 13, f"{f:.1f}%"), bar(X2, y, u / 10 * W2, c), t(X2 + u / 10 * W2 + 6, y + 13, f"{u:.1f}")]
    o += [f'<path d="M{x} {TOP-6}V{TOP+STEP*len(rows)-6}" stroke="{axis}"/>' for x in (X1, X2)]
    o += [t(24, H - 14, "A method that finds nothing also shows nothing unrelated, so read the two sides together.", soft, 12), "</svg>"]
    open(f"data/chart-{mode}.svg", "w", encoding="utf8").write("\n".join(o) + "\n")
