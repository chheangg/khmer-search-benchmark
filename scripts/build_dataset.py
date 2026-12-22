"""Build data/docs.tsv, data/queries.tsv, data/qrels.tsv from Khmer Wikipedia SQL dumps (titles CC BY-SA 4.0).
Query sets
  alias    redirect title -> its target article (written by Wikipedia editors, independent of any analyzer)
  partial  a complete article title that also occurs inside longer titles; relevant = titles containing it
  typo     title with ONE random Khmer code point deleted or substituted -> original article
  encoding title with a subscript/vowel typed in the other order (looks the same) -> original article
"""
import gzip, random, re, collections
random.seed(20261221)
KH = re.compile("[\u1780-\u17d3]")
def rows(t):
    pat = re.compile(r"\((\d+),((?:'(?:[^'\\]|\\.)*'|[^'()])*)\)[,;]?\s*$")
    for line in gzip.open(f"data/raw/{t}.sql.gz", "rt", encoding="utf-8", errors="replace"):
        # one or many tuples per line
        for m in re.finditer(r"\((\d+),((?:'(?:[^'\\]|\\.)*'|[^'()])*)\)(?=[,;]|\s*$)", line):
            yield int(m[1]), re.findall(r"'(?:[^'\\]|\\.)*'|[^,]+", m[2])
un = lambda s: re.sub(r"\\(.)", r"\1", s[1:-1]).replace("_", " ")
page = {}
for pid, f in rows("page"):
    if f[0] == "0": page[pid] = (un(f[1]), f[2] == "1")
docs = {p: t for p, (t, r) in page.items() if not r and KH.search(t)}
byt = {t: p for p, t in docs.items()}
Q = []
for src, f in rows("redirect"):
    if f[0] != "0" or src not in page: continue
    tgt = byt.get(un(f[1])); a = page[src][0]
    if tgt and KH.search(a) and a != docs[tgt]: Q.append(("alias", a, [tgt]))
base = "[\u1780-\u17b3]"
nclus = lambda s: len(re.findall("(?<!\u17d2)" + base, s))
titles = sorted(docs.values())
cand = [t for t in titles if 2 <= nclus(t) <= 5 and re.fullmatch("[\u1780-\u17d3]+", t)]
part = []
for t in cand:
    rel = [byt[u] for u in titles if re.search(re.escape(t) + "(?![\u17b4-\u17d3])", u) and not re.search("\u17d2" + re.escape(t), u)]
    if 2 <= len(rel) <= 50: part.append(("partial", t, rel))
Q += random.sample(part, min(500, len(part)))
pool = [t for t in titles if nclus(t) >= 4]
letters = [chr(c) for c in [*range(0x1780, 0x17A3), *range(0x17B6, 0x17C6)]]
for t in random.sample(pool, 500):
    i = random.choice([i for i, c in enumerate(t) if KH.match(c)])
    if random.random() < .5: q = t[:i] + t[i+1:]
    else:
        same = [c for c in letters if (c < "\u17a3") == (t[i] < "\u17a3") and c != t[i]]
        q = t[:i] + random.choice(same) + t[i+1:]
    Q.append(("typo", q, [byt[t]]))
sw = re.compile("(\u17d2[\u1780-\u17a2])([\u17b7-\u17bd])")
enc = [t for t in pool if sw.search(t)]
for t in random.sample(enc, min(500, len(enc))): Q.append(("encoding", sw.sub(r"\2\1", t, count=1), [byt[t]]))
open("data/docs.tsv", "w").writelines(f"{p}\t{t}\n" for p, t in docs.items())
with open("data/queries.tsv", "w") as q, open("data/qrels.tsv", "w") as r:
    for i, (k, s, rel) in enumerate(Q):
        q.write(f"{k}-{i}\t{s}\n"); r.write(f"{k}-{i}\t{' '.join(map(str, rel))}\n")
print(len(docs), "docs", collections.Counter(k for k, *_ in Q))
