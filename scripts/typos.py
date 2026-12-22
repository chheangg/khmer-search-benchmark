"""Real misspellings from search sessions: huggingface.co/datasets/seanghay/khmer-spelling-corrections (CC BY-SA 4.0).

Writes data/typos/{learn,test}/: docs.tsv, queries.tsv. A word is always in only one half. Look only at learn when changing rules.
"""
import collections, hashlib, json, pathlib, re, urllib.request
U = "https://datasets-server.huggingface.co/rows?dataset=seanghay%2Fkhmer-spelling-corrections&config=default&split=train&offset={}&length=100"
out = pathlib.Path("data/typos"); src = out / "pairs.json"
if not src.exists():
    rows, n = [], 1
    while len(rows) < n:
        r = json.load(urllib.request.urlopen(U.format(len(rows)), timeout=30)); n = r["num_rows_total"]; rows += [x["row"] for x in r["rows"]]
    src.write_text(json.dumps(rows, ensure_ascii=False, indent=0))
rows = json.loads(src.read_text()); words = sorted({r["correction"] for r in rows})
titles = [l.rstrip("\n").split("\t") for l in open("data/docs.tsv", encoding="utf8")]
for half in ("learn", "test"):
    d = out / half; d.mkdir(exist_ok=True)
    # every correct word is a document of its own, among all the Wikipedia titles
    (d / "docs.tsv").write_text("".join("\t".join(t) + "\n" for t in titles) + "".join(f"w{i}\t{w}\n" for i, w in enumerate(words)))
    q = []
    for r in rows:
        w = r["correction"]
        if (int(hashlib.sha1(w.encode()).hexdigest(), 16) % 2 == 0) == (half == "learn"):
            q += [f"typo\t{r['misspelling']}\tw{words.index(w)}\t{w}\n", f"correct spelling\t{w}\tw{words.index(w)}\n"]
    (d / "queries.tsv").write_text("".join(dict.fromkeys(q)))
    print(half, sum(x.startswith("typo") for x in q), "typos")
