#!/bin/sh
# Splits the same text with every other tool, then scores them all the same way. Needs Rust and Python. Run from the main folder, after run.sh.
set -e
python3 scripts/typos.py && python3 scripts/other_tools/prepare.py
[ -d runs-other/venv ] || { python3 -m venv runs-other/venv; runs-other/venv/bin/pip -q install khmer-nltk==1.6 khmercut==0.2.0; }
cargo build -q --release --manifest-path scripts/other_tools/Cargo.toml --target-dir runs-other/target
for t in charabia ktc; do runs-other/target/release/seg $t < runs-other/text.txt > runs-other/$t.seg; done
for t in khmernltk khmercut; do runs-other/venv/bin/python scripts/other_tools/segment.py $t runs-other/text.txt > runs-other/$t.seg; done
java -cp "target/classes:$(cat target/cp.txt)" khmersearch.SegBench runs-other | tee data/results-other-tools.md
