import sys
which=sys.argv[1]
if which=='khmernltk':
    from khmernltk import word_tokenize as f
else:
    from khmercut import tokenize as f
for l in open(sys.argv[2],encoding='utf8'):
    l=l.rstrip('\n'); sys.stdout.write('\t'.join(x.strip() for x in (f(l) if l else []) if x.strip())+'\n')
