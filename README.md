# Fixing Khmer search

Khmer is written without spaces between words. Search engines that are not told how to handle this
index a whole title as one token, so searching for a word inside the title finds nothing.

## What Spotify does (Songs tab, visible top 10, one account, 21 Dec 2026)

Target song: នឹកអូនជានិច្ច, Sinn Sisamouth.

| Query | Target in top 10 |
|---|---|
| នឹកអូនជានិច្ច (full title) | yes, #1 |
| នឹកអូនជានិច (final subscript missing) | yes, #1 |
| ជានិច (incomplete last word) | yes, #3 |
| អូនជានិច្ច (correct, exact end of the title) | **no** |
| និកអូនជានិច្ច (one vowel wrong) | **no** |
| ខ្ញុំនឹកអូនគ្រប់ពេល ("I miss you all the time") | **no** |

Also, សង្ឃឹម and the same word with vowel and subscript typed in the other order look identical but return
different lists. Spotify's search is server-side and closed, so its cause is inferred from behaviour, not confirmed.

## Three separate problems

1. **Segmentation.** Lucene's `StandardTokenizer` deliberately keeps a run of Khmer as one token.
   `ICUTokenizer` uses a dictionary: better, but ជានិច becomes ជា + និច and no longer matches ជានិច្ច.
2. **Encoding and spelling.** The same visible syllable can be typed in several code point orders.
3. **Meaning.** Needs embeddings on top of the above. Not benchmarked here.

## Results

14,557 Khmer Wikipedia titles, Lucene 10.6.1, BM25, queries built with Lucene's `QueryBuilder` (OR). recall@10:

| Analyzer | alias (3,843) | partial (500) | typo (500) | encoding (500) |
|---|---|---|---|---|
| StandardAnalyzer (Lucene default) | 0.177 | 0.523 | 0.294 | 0.428 |
| ICUTokenizer (dictionary) | 0.613 | 0.896 | 0.732 | 0.864 |
| **KhmerBigramFilter (proposed)** | **0.733** | **0.989** | **0.980** | **1.000** |

MRR and confidence intervals: [data/results-querybuilder.md](data/results-querybuilder.md). Reproduce with `./run.sh`
(needs Java 21, Maven and Python 3).

`KhmerBigramFilter` splits Khmer into orthographic clusters (base, subscripts, vowels, signs), puts each cluster in a
canonical order, treats some look-alike spellings as equal, and indexes pairs of neighbouring clusters. It needs no
dictionary. The source is in [src/main/java/org/apache/lucene/analysis/km](src/main/java/org/apache/lucene/analysis/km).

[data/results.md](data/results.md) has earlier experiments that score every n-gram as an independent term. Those reach
0.75 to 0.77 on `alias`, but indexing and querying both single clusters and pairs makes Lucene's `QueryBuilder` fail with
`TooManyClauses` on longer queries (seen from 18 characters with the existing `CJKBigramFilter`).

### Random searches on real songs

2,003 songs from two personal playlists (364 with Khmer titles), with title, artist and album as separate fields.
Three random runs of 5,600 searches each. Share of searches with the right song in the top 10, range over the runs:

| Search made from a title | StandardAnalyzer | ICUTokenizer | KhmerBigramFilter |
|---|---|---|---|
| random piece | 0% | 77-79% | **99.7-100%** |
| end of the title | 0% | 83-85% | **100%** |
| different typing order | 0% | 78-80% | **100%** |
| mixed spelling | 0% | 84-88% | **100%** |
| piece with an extra space | 0-0.1% | 58-61% | **98-99%** |
| piece + artist name | 34-38% | 72-74% | **94%** |
| piece with one typo | 0% | 45-46% | **81-82%** |
| all of these at once | 0% | 33-35% | **72-74%** |

StandardAnalyzer scores 0% because every search is a part or a variation of a title, never the exact title. The variations
follow the same rules the filter normalizes, so 100% there shows that the rules work, not how often people type that way.
The song list is private and not in this repository; run it on your own with `scripts/song_queries.py` and `SongBench`.

#### Finding short searches with a typo

One typo in a short search can break all of its pairs. A second field with single clusters only (`outputBigrams=false`),
searched together with the pairs at equal weight, recovers most of them. Two random runs on the songs, and the Wikipedia
sets (`BoostBench`), right answer in the top 10:

| Search | pairs | pairs + singles field |
|---|---|---|
| songs: one typo | 81-82% | **96-98%** |
| songs: all variations at once | 74% | **98-99%** |
| songs: piece + artist name | 94% | **99-100%** |
| Wikipedia: alias | 73.3% | **76.6%** |
| Wikipedia: typo | 98.0% | **99.8%** |

Speed on Khmer titles, one thread: StandardTokenizer 158 M chars/s, ICUTokenizer 15 M, KhmerBigramFilter 28 M.

A random sample of 14 of these searches (without typos) on Spotify, Songs tab, 21 Dec 2026: 5 found the song in the top 10.
Spotify searches a far larger catalogue, so this is not a like-for-like comparison. It did find some titles from a middle
piece, so it does more than match whole titles.

### Read the numbers with care

- `alias` is the fairest set: redirects written by Wikipedia editors. Some cannot be solved from text alone.
- The look-alike spelling rules were chosen by a native speaker after looking at patterns in the `alias` set, so the
  gain from those rules (about 0.003) is not measured on unseen data.
- `partial` defines relevance as "title contains the query", which favours n-gram methods.
- `typo` and `encoding` errors are generated, not collected from real users.
- Titles are short, like song titles. Results for long documents may differ.

## Prior art

- Wikimedia: [reordering analysis](https://www.mediawiki.org/wiki/User:TJones_(WMF)/Notes/Khmer_Reordering_Analysis_Analysis),
  [MIT code](https://github.com/Trey314159/KhmerSyllableReordering) (ported here, see [NOTICE](NOTICE)), deployed as `khmer_syll_reorder` in search-extra.
- Meilisearch: [Khmer segmenter, 2023](https://github.com/meilisearch/charabia/pull/203);
  Thai [issue #385](https://github.com/meilisearch/charabia/issues/385) and [PR #384](https://github.com/meilisearch/charabia/pull/384) address the same defects, using character clusters.
- Lucene: Thai work in 10.6, e.g. [#16721](https://github.com/apache/lucene/issues/16721); [CJK unigrams + bigrams](https://github.com/apache/lucene/issues/5354).
- Typesense: [#228](https://github.com/typesense/typesense/issues/228), open, writing systems without spaces.
- [KSE-Web](https://arxiv.org/abs/2608.21365): on Khmer web documents, character n-gram BM25 (nDCG 0.876) was level with hybrid (0.871) and beat dense retrieval.
- [Khmer Word Search](https://arxiv.org/abs/2112.08918): normalization, spellcheck and word embeddings.

## Data and licences

Titles in `data/` come from Khmer Wikipedia dumps, CC BY-SA 4.0. The reordering is ported from MIT code, (c) 2021 Trey Jones.

Code, tests and benchmark were written with Claude Code. The spelling rules were decided by a native Khmer speaker.
