"""Writes runs-other/{meta.tsv,text.txt}: every title and search, one per line, for the other tools to split. Run scripts/typos.py first."""
import pathlib
out = pathlib.Path("runs-other"); out.mkdir(exist_ok=True)
rd = lambda f: [l.rstrip("\n").split("\t") for l in open(f, encoding="utf8")]
rel = dict(rd("data/qrels.tsv"))
rows = [("W" if p[0][0] == "w" else "D", p[0], p[1]) for p in rd("data/typos/test/docs.tsv")]
rows += [(i.split("-")[0], rel[i], t) for i, t in rd("data/queries.tsv")]
rows += [("real " + p[0], p[2], p[1]) for p in rd("data/typos/test/queries.tsv")]
(out / "meta.tsv").write_text("".join(f"{a}\t{b}\n" for a, b, _ in rows)); (out / "text.txt").write_text("".join(" ".join(t.split()) + "\n" for *_, t in rows))
