# Fixing Khmer search

If you misspell a Khmer word, most search finds nothing. Khmer has no spaces between words, so search software guesses where each word
starts and ends, and one wrong letter breaks the guess. This project measures how bad that is, and tests a way that doesn't guess words
and doesn't correct spelling.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="data/chart-typos-dark.svg">
  <img src="data/chart-typos-light.svg" alt="How many of 447 real Khmer misspellings each search method finds">
</picture>

## How it works

Every title is stored in two ways, and a search is cut the same way. For ត្បូង:

1. **Pairs of neighbouring syllables**, with the spelling kept.
2. **Small letter pieces.** Letters that sound alike become one letter first (ដ and ត, ជ and ច). The text is then cut into neighbouring letters,
   letters one apart, and the first and last letter.

A misspelled word still shares most of its pieces with the right one. Both parts are scored with BM25, the standard search formula, and added.
There is no dictionary and no trained model.

## Results

"Found" means the right answer is in the first 10 results. The second number is how often it is first.

| Found / first, out of 100 | Real misspellings (447) | Typos fixed on Wikipedia (945) | The same Wikipedia typos, inside long text (582) |
|---|---|---|---|
| Lucene default | 0 / 0 | 0 / 0 | 0 / 0 |
| ICU word splitter | 11 / 9 | 68 / 48 | 30 / 23 |
| ICU + fuzzy search (the usual typo setting) | 47 / 31 | 72 / 56 | 30 / 22 |
| 2-letter pieces | 81 / 48 | 99 / 93 | 50 / 44 |
| 3-letter pieces | 71 / 42 | 98 / 89 | 68 / 59 |
| Simple spell check | 94 / 64 | 100 / 95 | not possible |
| **This method** | **92 / 58** | **99 / 94** | **68 / 59** |

- **Compared with word splitting, the gap is large everywhere.** Fuzzy search doesn't close it, because a typo also changes where the words are cut.
- **A simple spell check is just as good on single words.** It compares the search with every title, so it can't search inside a text.
- **In long text, plain 3-letter pieces do as well as this method.** On the 447 misspellings they find much less (71 against 92).
- **What each part adds** on the 447 misspellings: the first and last letter do most of the work (81 to 91 found). The sound rules add about 4 more.
  Syllable pairs don't help with typos. They help when you type only part of a title, and in long text.

## Read the numbers with care

- About 6 of the 10 results shown for a typo are unrelated. The right word is usually near the top, the rest is noisy.
- The 447 misspellings come from real search sessions, each made by at least 5 people. The rules were written while looking at the other half
  of that set. 9 typos ended up in both halves.
- The Wikipedia typos were collected after the rules were final. Some are small rewordings, and many are long phrases, which are easy to find.
- Letter pieces are an old idea. What this project adds is putting them together for Khmer and measuring them on real typos.

## Two versions

- **The method above** is the newer one. Its code, data scripts and results for other languages are in
  [abugida-search-benchmark](https://github.com/chheangg/abugida-search-benchmark).
- **The syllable-pair filter** (`KhmerBigramFilter`) is the first version, in this repository and
  [proposed to Apache Lucene](https://github.com/apache/lucene/pull/17194). By itself it finds 51 of the 447 misspellings, with about 3 unrelated results.
  With the example rules in `KhmerQuery` it finds 63, with about 1.

[DETAILS.md](DETAILS.md) has everything about the first version: ten other Khmer tools, songs, web pages, Spotify, and how to run it (`./run.sh`).

## Earlier work this builds on

- Rina Buoy, Nguonly Taing and Sovisal Chenda, [Khmer Word Search: Challenges, Solutions, and Semantic-Aware Search](https://arxiv.org/abs/2112.08918)
  (2021). They matched misspelled Khmer words by sound first, with a trained sound model that corrects the search. They also point out that ត and ដ look the
  same as subscripts, and that spelling mistakes break word segmentation. Here letters that sound alike are merged when the text is indexed, without correcting anything.
- Channa Van and Wataru Kameyama (2014): pieces of several syllables for Khmer search. Known here only through papers that cite it.
- Jesús Vilares, Manuel Vilares and Juan Otero, [Managing misspelled queries in IR applications](https://doi.org/10.1016/j.ipm.2010.08.004) (2011):
  letter pieces hold up well against misspelled Spanish searches.
- Trey Jones, [Permuting Khmer](https://diff.wikimedia.org/2020/06/02/permuting-khmer-restructuring-khmer-syllables-for-search/): putting the letters of a syllable in one order. Ported here, see [NOTICE](NOTICE).

## Data and licences

The misspellings are from [seanghay/khmer-spelling-corrections](https://huggingface.co/datasets/seanghay/khmer-spelling-corrections) (CC BY-SA 4.0). Titles and
edits are from Khmer Wikipedia (CC BY-SA 4.0). The rest is listed in [DETAILS.md](DETAILS.md).

The code and tests were written with Claude Code. The spelling rules and the checks of real searches are by a native Khmer speaker, who is not a linguist.
Corrections are welcome.
