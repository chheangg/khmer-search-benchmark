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
