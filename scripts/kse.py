"""KSE-Web3K: huggingface.co/datasets/Backkh/KSE-Web3K (CC BY-NC-ND 4.0, so it is downloaded and not included here).

Writes data/raw/kse/{docs,queries}.tsv for KseBench.
"""
import csv, json, pathlib, urllib.request
d = pathlib.Path("data/raw/kse"); d.mkdir(parents=True, exist_ok=True)
for f in ("documents.jsonl", "queries.csv", "qrels_silver_v2.csv"):
    if not (d / f).exists(): urllib.request.urlretrieve(f"https://huggingface.co/datasets/Backkh/KSE-Web3K/resolve/main/data/{f}", d / f)
one = lambda s: " ".join((s or "").split())
docs = [json.loads(l) for l in open(d / "documents.jsonl", encoding="utf-8-sig") if l.strip()]
(d / "docs.tsv").write_text("".join(f"{x['doc_id']}\t{one(x['title'])}\t{one(x['text'])}\n" for x in docs))
rel = {}
for r in csv.DictReader(open(d / "qrels_silver_v2.csv", encoding="utf-8-sig")): rel.setdefault(r["query_id"], []).append(f"{r['doc_id']}:{r['relevance']}")
qs = list(csv.DictReader(open(d / "queries.csv", encoding="utf-8-sig")))
(d / "queries.tsv").write_text("".join(f"{q['query_type']}\t{one(q['query'])}\t{','.join(rel.get(q['query_id'], []))}\n" for q in qs))
print(len(docs), "pages,", len(qs), "searches,", sum(q["query_id"] in rel for q in qs), "with judgments")
