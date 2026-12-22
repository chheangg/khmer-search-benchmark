"""Songs from before 1975: huggingface.co/datasets/navinnseab/khmer-song-before-1975 (MIT). Run typos.py first.

Writes data/songs/{docs.tsv,queries.tsv}: title and singer, and real misspellings (test half only) of words in the titles.
"""
import json, pathlib, random, time, unicodedata, urllib.request
from concurrent.futures import ThreadPoolExecutor
U = "https://datasets-server.huggingface.co/rows?dataset=navinnseab%2Fkhmer-song-before-1975&config=default&split=train&offset={}&length=100"
out = pathlib.Path("data/songs"); out.mkdir(parents=True, exist_ok=True); src = out / "songs.json"
def get(o):
    for i in range(6):
        try: return json.load(urllib.request.urlopen(U.format(o), timeout=30))
        except Exception:
            if i == 5: raise
            time.sleep(2 ** i)
if not src.exists():
    first = get(0); n = first["num_rows_total"]
    with ThreadPoolExecutor(3) as p: pages = [first, *p.map(get, range(100, n, 100))]
    src.write_text(json.dumps([[" ".join((x["row"][k] or "").replace("\u200b", "").split()) for k in ("title", "singer")] for r in pages for x in r["rows"]], ensure_ascii=False, indent=0))
songs = list(dict.fromkeys(map(tuple, json.loads(src.read_text())))); R = random.Random(1); q = []
for l in open("data/typos/test/queries.tsv", encoding="utf8"):
    kind, text, _, *w = l.rstrip("\n").split("\t")
    if kind != "typo": continue
    has = [i for i, (t, _) in enumerate(songs) if w[0] in t]
    if 1 <= len(has) <= 10: i = R.choice(has); q += [f"typo\t{text}\ts{i}\t{w[0]}\n", f"correct spelling\t{w[0]}\ts{i}\n"]
(out / "docs.tsv").write_text("".join(f"s{i}\t{t}\t{a}\n" for i, (t, a) in enumerate(songs))); (out / "queries.tsv").write_text("".join(dict.fromkeys(q)))
print(len(songs), "songs,", sum(x.startswith("typo") for x in q), "typos")
