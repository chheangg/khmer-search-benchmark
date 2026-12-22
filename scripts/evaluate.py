"""Recall@10 and MRR@10 per query set, with paired-bootstrap 95% CI of the recall gain over a baseline run."""
import sys, glob, os, random, collections
rd = lambda f: {l.split("\t")[0]: l.rstrip("\n").split("\t")[1].split() for l in open(f)}
qrels, base = rd("data/qrels.tsv"), sys.argv[1] if len(sys.argv) > 1 else "standard"
runs = {os.path.basename(f)[:-4]: rd(f) for f in glob.glob((sys.argv[2] if len(sys.argv) > 2 else "runs") + "/*.tsv")}
sets = collections.defaultdict(list)
for q in qrels: sets[q.split("-")[0]].append(q)
def rec(r, q): R = set(qrels[q]); return len(R & set(r[q])) / min(10, len(R))
def rr(r, q): return next((1/(i+1) for i, d in enumerate(r[q]) if d in qrels[q]), 0)
order = ["standard", "icu", "icu+reorder", "trigram", "cluster", "cluster+fold", "hybrid"]
order = [a for a in order if a in runs] + sorted(set(runs) - set(order))
print("| set (n) | analyzer | recall@10 | MRR@10 | nothing found | gain vs %s (95%% CI) |\n|---|---|---|---|---|---|" % base)
for s, qs in sets.items():
    for a in order:
        r = runs[a]; x = [rec(r, q) for q in qs]; d = [i - rec(runs[base], q) for i, q in zip(x, qs)]
        rnd = random.Random(1); b = sorted(sum(rnd.choices(d, k=len(d)))/len(d) for _ in range(1000))
        ci = "–" if a == base else f"{sum(d)/len(d):+.3f} [{b[25]:+.3f}, {b[974]:+.3f}]"
        print(f"| {s} ({len(qs)}) | {a} | {sum(x)/len(x):.3f} | {sum(rr(r,q) for q in qs)/len(qs):.3f} | {sum(not r[q] for q in qs)/len(qs):.1%} | {ci} |")
