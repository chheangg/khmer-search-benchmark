"""segment.py tool file [source folder]: splits every line into words, separated by tabs."""
import sys
which = sys.argv[1]
if which == "khmernltk":
    from khmernltk import word_tokenize as f
elif which == "khmercut":
    from khmercut import tokenize as f
elif which == "khmerns":
    import khmerns
    f = lambda s: khmerns.tokenize(khmerns.normalize(s))
elif which == "viterbi":
    sys.path.insert(0, sys.argv[3])
    from khmer_segmenter import KhmerSegmenter
    f = KhmerSegmenter().segment
for l in open(sys.argv[2], encoding="utf8"):
    l = l.rstrip("\n")
    print("\t".join(x.strip() for x in (f(l) if l else []) if x.strip()))
