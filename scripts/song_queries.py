"""Random searches from a private song list (TSV: title, artist, album). Usage: song_queries.py songs.tsv outdir [seed] [n]
Each query is made from one song; that song is the only answer counted as correct. Text that occurs in more than 10
titles is skipped, because then a top-10 list cannot be judged by one song."""
import random, re, sys
src, out, seed, n = sys.argv[1], sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 1, int(sys.argv[4]) if len(sys.argv) > 4 else 700
R = random.Random(seed)
rows = sorted({tuple(l.rstrip("\n").split("\t")) for l in open(src)})
CL = re.compile("[\u1780-\u17b3](?:\u17d2[\u1780-\u17b3]|[\u17b4-\u17d1\u17d7\u17dd])*")
UNIT = re.compile("\u17d2[\u1780-\u17b3]|.")
titles = [r[0] for r in rows]
runs = [(i, m[0]) for i, t in enumerate(titles) for m in re.finditer("[\u1780-\u17d3\u17d7\u17dd]+", t) if len(CL.findall(m[0])) >= 4]

def piece(s, end=False):
    c = CL.findall(s); k = R.randint(3, max(3, len(c) - 1))
    a = len(c) - k if end else R.randint(0, len(c) - k)
    return "".join(c[a:a + k])
def typo(s):
    i = R.randrange(len(s)); ch = s[i]
    if R.random() < .5: return s[:i] + s[i+1:]
    pool = range(0x1780, 0x17A3) if ch < "\u17a3" else range(0x17B6, 0x17C6)
    return s[:i] + chr(R.choice(pool)) + s[i+1:]
def order(s):  # another typing order for clusters with several parts; vowels may be typed in halves
    def f(m):
        c = m[0].replace("\u17c4", "\u17c1\u17b6") if R.random() < .5 else m[0]
        c = c.replace("\u17be", "\u17c1\u17b8") if R.random() < .5 else c
        u = UNIT.findall(c[1:])
        # keep the relative order of equal kinds: swapping two subscripts or two vowels can change the word
        kind = lambda x: 0 if x[0] == "\u17d2" else 1 if "\u17b6" <= x <= "\u17c5" else 2
        if len({kind(x) for x in u}) > 1:
            ks = [kind(x) for x in u]; R.shuffle(ks); it = {k: iter([x for x in u if kind(x) == k]) for k in set(ks)}
            u = [next(it[k]) for k in ks]
        return c[0] + "".join(u)
    return CL.sub(f, s)
def spelling(s):
    s = re.sub("\u17d2[\u178a\u178f]", lambda m: "\u17d2" + R.choice("\u178a\u178f"), s)
    s = re.sub("[\u17b7\u17b9]", lambda m: R.choice("\u17b7\u17b9"), s)
    return re.sub("[\u17bb\u17c9\u17ca](?=[\u17b7-\u17ba\u17be])", lambda m: R.choice("\u17bb\u17c9\u17ca"), s)
def space(s):
    c = CL.findall(s); i = R.randint(1, len(c) - 1); return "".join(c[:i]) + R.choice([" ", "\u200b"]) + "".join(c[i:])
kinds = {
    "piece of title": lambda s, r: piece(s), "end of title": lambda s, r: piece(s, True), "one typo": lambda s, r: typo(piece(s)),
    "typing order": lambda s, r: order(s), "mixed spelling": lambda s, r: spelling(s), "extra space": lambda s, r: space(piece(s)),
    "piece + artist": lambda s, r: piece(s) + " " + r[1].split(",")[0],
    "everything at once": lambda s, r: typo(order(spelling(space(piece(s))))),
}
q = []
for k, f in kinds.items():
    made = tries = 0
    while made < n and tries < n * 200:
        tries += 1; i, s = R.choice(runs); x = f(s, rows[i])
        if k in ("typing order", "mixed spelling") and x == s: continue
        if k in ("piece of title", "end of title") and sum(x in t for t in titles) > 10: continue
        q.append((k, x, i)); made += 1
open(f"{out}/docs.tsv", "w").writelines("%d\t%s\t%s\t%s\n" % (i, *r) for i, r in enumerate(rows))
open(f"{out}/queries.tsv", "w").writelines(f"{k}\t{x}\t{i}\n" for k, x, i in q)
print(len(rows), "songs;", len(runs), "Khmer title parts;", len(q), "queries")
