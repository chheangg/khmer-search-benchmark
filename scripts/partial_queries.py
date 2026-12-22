"""Words, parts of a sentence and unfinished words made from titles. Usage: partial_queries.py docs.tsv [other_docs.tsv] outdir seed n"""
import random, re, sys
src, other, out, seed, n = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), int(sys.argv[5])
R = random.Random(seed); K = "[\u1780-\u17d3\u17d7\u17dd]+"
CL = re.compile("[\u1780-\u17b3](?:\u17d2[\u1780-\u17b3]|[\u17b4-\u17d1\u17dd])*")
rows = [l.rstrip("\n").split("\t") for l in open(src)]; text = [" ".join(r[1:]).replace("\u200b", "") for r in rows]
runs = [(r[0], m[0]) for r in rows for m in re.finditer(K, r[1].replace("\u200b", "")) if len(CL.findall(m[0])) >= 4]
def rare(q): return sum(q in t for t in text) <= 10
def cut(s, a, b): c = CL.findall(s); return "".join(c[a:b]), c
def word(s):
    k = R.randint(2, 3); c = CL.findall(s); a = R.randint(0, len(c) - k); return "".join(c[a:a+k])
def sentence(s):
    c = CL.findall(s); k = R.randint(min(4, len(c)-1), len(c) - 1); a = R.randint(0, len(c) - k); return "".join(c[a:a+k])
def unfinished(s):  # stop typing in the middle of a cluster
    c = CL.findall(s); ends = [i for i in range(1, len(c)) if len(c[i]) > 1]
    if not ends: return None
    e = R.choice(ends); a = R.randint(max(0, e - 5), e - 1); return "".join(c[a:e]) + c[e][:R.randint(1, len(c[e]) - 1)]
def typo(s):
    s = sentence(s); i = R.randrange(len(s)); pool = range(0x1780, 0x17A3) if s[i] < "\u17a3" else range(0x17B6, 0x17C6)
    return s[:i] + (chr(R.choice(pool)) if R.random() < .5 else "") + s[i+1:]
q = []
for k, f in (("full word", word), ("part of a sentence", sentence), ("unfinished word", unfinished), ("one typo", typo)):
    made = 0
    for _ in range(n * 200):
        if made == n: break
        i, s = R.choice(runs); x = f(s)
        if not x or x.endswith("\u17d2") and len(x) < 3 or (k != "one typo" and not rare(x)): continue
        q.append((k, x, i)); made += 1
absent = [m[0] for l in open(other) for m in re.finditer(K, l.split("\t")[1])]; made = 0
if other != src:
    for _ in range(n * 200):
        if made == n: break
        c = CL.findall(R.choice(absent))
        if len(c) < 2: continue
        x = "".join(c[:R.randint(2, min(4, len(c)))])
        if any(x in t for t in text): continue
        q.append(("not in the songs", x, "-1")); made += 1
open(out + "/docs.tsv", "w").writelines("\t".join(r) + "\n" for r in rows); open(out + "/queries.tsv", "w").writelines("\t".join(x) + "\n" for x in q)
print(out, len(q))
