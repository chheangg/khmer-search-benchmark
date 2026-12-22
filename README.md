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

**Long text** is also cut into windows of 32 letters that overlap by half. A text counts as much as its best window, compared with the search letter by letter.
This is used for searches of up to 16 letters. Longer searches use the whole text.

## Results

"Found" means the right answer is in the first 10 results. The second number is how often it is first.

| Found / first, out of 100 | Real misspellings (447) | Typos fixed on Wikipedia (945) | Wikipedia typos inside long text (582), with windows |
|---|---|---|---|
| Lucene default\* | 0 / 0 | 0 / 0 | 0 / 0 |
| ICU word splitter\* | 11 / 9 | 68 / 48 | 30 / 23 |
| ICU + fuzzy search (a usual typo setting) | 47 / 31 | 72 / 56 | 59 / 49 |
| 2-letter pieces | 81 / 48 | 99 / 93 | 84 / 72 |
| 3-letter pieces | 71 / 42 | 98 / 89 | 86 / 74 |
| Simple spell check, then search | 94 / 64 | 100 / 95 | 87 / 83 |
| **This method** | **92 / 58** | **99 / 94** | **87 / 75** |

\*Searched the usual way, in whole texts without windows.

- **Compared with word splitting, the gap is large everywhere.** Fuzzy search doesn't close it, because a typo also changes where the words are cut.
- **A simple spell check does as well, and puts the right one first more often.** It needs a word list, and here the list always had the right word in it. This method is for when
  you don't have one.
- **What each part adds** on the 447 misspellings: the first and last letter do most of the work (81 to 91 found). The sound rules add about 4 more.
  Syllable pairs don't help with typos. They help when you type only part of a title, and in long text.

### Against a real Khmer spellchecker

[AKARA](https://github.com/Socret360/akara-python) is an open-source Khmer spellchecker with its own dictionary. Here every method searches that dictionary.

| Found / first, 428 Khmer misspellings among 41,552 dictionary words | |
|---|---|
| ICU + fuzzy | 43 / 14 |
| 3-letter pieces | 57 / 26 |
| 2-letter pieces | 66 / 29 |
| Spell check | 78 / 34 |
| AKARA | 80 / 32 |
| **This method** | **80 / 35** |
| This method + second look | 85 / 39 |

This method and AKARA are level. Everything scores lower than in the first table because there are more similar words to choose from, so the 92 above is for a smaller list (15,269).
The second look compares the first 100 results letter by letter. It helps in dictionaries and is off by default.

### Long text

The 582 Wikipedia typos again, searched in 60,000 paragraphs. The windows were set up on Thai and not changed for Khmer.

| Found / first, out of 100 | Whole text | Best window |
|---|---|---|
| ICU + fuzzy search | 30 / 22 | 59 / 49 |
| 2-letter pieces | 50 / 44 | 84 / 72 |
| 3-letter pieces | 68 / 59 | 86 / 74 |
| **This method** | 68 / 59 | **87 / 75** |

- **The windows do most of the work here.** Every method improves a lot with them, fuzzy search too, which goes from 30 to 59.
- With windows, this method is 3 points ahead of 2-letter pieces (95% interval 1 to 5). The 1 point over 3-letter pieces could be chance (-0.3 to 2.7).
- The windows have to be indexed as texts of their own, so the index more than doubles.

## Read the numbers with care

- About 6 of the 10 results shown for a typo are unrelated. The right word is usually near the top, the rest is noisy.
- The 447 misspellings come from real search sessions, each made by at least 5 people, and at most two letters off. The rules were written while looking at the other half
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
