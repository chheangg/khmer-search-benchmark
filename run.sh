#!/bin/sh
# Rebuild everything: compile, fetch dumps if absent, build dataset, run, score.
set -e
cd "$(dirname "$0")"
mvn -q compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt
mkdir -p data/raw
for t in page redirect; do
  [ -f data/raw/$t.sql.gz ] || curl -fsS -o data/raw/$t.sql.gz https://dumps.wikimedia.org/kmwiki/latest/kmwiki-latest-$t.sql.gz
done
[ -f data/docs.tsv ] || python3 scripts/build_dataset.py
java -cp "target/classes:$(cat target/cp.txt)" khmersearch.Bench data/docs.tsv data/queries.tsv runs
python3 scripts/evaluate.py > data/results.md
# the filter proposed for Lucene, through Lucene's own QueryBuilder
java -cp "target/classes:$(cat target/cp.txt)" khmersearch.QueryBench data/docs.tsv data/queries.tsv runs-qb
python3 scripts/evaluate.py icu runs-qb | tee data/results-querybuilder.md
