#!/bin/sh
# Splits the same text with every other tool, then scores them all the same way. Needs Rust and Python. Run from the main folder, after run.sh.
set -e
python3 scripts/typos.py && python3 scripts/other_tools/prepare.py
[ -d runs-other/venv ] || { python3 -m venv runs-other/venv; runs-other/venv/bin/pip -q install khmer-nltk==1.6 khmercut==0.2.0 khmerns==0.0.4; }
cargo build -q --release --manifest-path scripts/other_tools/Cargo.toml --target-dir runs-other/target
for t in charabia ktc; do runs-other/target/release/seg $t < runs-other/text.txt > runs-other/$t.seg; done
for t in khmernltk khmercut; do runs-other/venv/bin/python scripts/other_tools/segment.py $t runs-other/text.txt > runs-other/$t.seg; done
# khmer_segmenter's dictionary is for noncommercial use, so it is downloaded and not part of this repository
get() { [ -d runs-other/$1 ] || git clone -q $2 runs-other/$1; git -C runs-other/$1 checkout -q $3; }
get khmer_segmenter https://github.com/Sovichea/khmer_segmenter d21973f2860663c9e1f183094e56cb79c39da8fd
get chamkho https://codeberg.org/mekong-lang/chamkho 90ac5090787bda4f6d8c459132189e6a1b9d8d40
cargo build -q --release --manifest-path runs-other/chamkho/Cargo.toml --target-dir runs-other/target
runs-other/target/release/wordcut -l khmer -s "$(printf '\t')" < runs-other/text.txt > runs-other/chamkho.seg
runs-other/venv/bin/python scripts/other_tools/segment.py khmerns runs-other/text.txt > runs-other/khmerns.seg
runs-other/venv/bin/python scripts/other_tools/segment.py viterbi runs-other/text.txt runs-other/khmer_segmenter/src > runs-other/viterbi.seg
java -cp "target/classes:$(cat target/cp.txt)" khmersearch.SegBench runs-other | tee data/results-other-tools.md
