# Details and earlier experiments

The short version is in the [README](README.md). This page covers the Lucene filter (`KhmerBigramFilter`), the example rules (`KhmerQuery`), and the other Khmer tools.

Khmer has no spaces between words, and people often spell the same word in different ways. Most search is not built for either,
so songs, names and pages are there but people can't find them.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="data/chart-dark.svg">
  <img src="data/chart-light.svg" alt="If you misspell a Khmer word, can search still find it? How often each method finds the right word, and how many unrelated results it shows. The numbers are in the table under Other tools.">
</picture>

- **Splitting Khmer into words first is the usual way, but it breaks on typos.** One wrong letter and the word isn't recognized, so it is found less
  than 20 times out of 100. The general word splitters were made to split correctly spelled text. A low score here doesn't mean they are bad at that.
- **Cutting text into 2 or 3 letters finds the most**, but more than half of what it shows is unrelated.
- **This project is in between.** It pairs up neighbouring syllables (`KhmerBigramFilter`) instead of guessing words. With the typo rules it finds 63 out of 100
  and shows about 1 unrelated result.

\*Lucene's default shows nothing unrelated because it finds nothing.

The filter is [proposed to Apache Lucene](https://github.com/apache/lucene/pull/17194). The typo rules (`KhmerQuery`) are example code in this repository,
not part of that proposal. [All numbers and tool versions](#other-tools).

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
searched together with the pairs at equal weight, recovers most of them. **Do not use it like that in an app:** it finds the
right song, but this table did not count unrelated results, and a short search such as លុយ also returned every song with a
យ in it. See "Real typos and partial words" for a version that avoids this. Two random runs on the songs, and the Wikipedia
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

### Real typos and partial words

[khmer-spelling-corrections](https://huggingface.co/datasets/seanghay/khmer-spelling-corrections) has 917 misspellings from
real Khmer search sessions, each made by at least 5 people. They are split in half by word. The rules were written while
looking at one half (470); these are the results on the other half (447), searched among 14,557 Wikipedia titles plus every
correct word. A result is unrelated if it contains neither the typed text nor the correct word.

| System | typo finds the word (top 10) | at #1 | unrelated results per search |
|---|---|---|---|
| ICUTokenizer | 11.0% | 8.7% | 5.1 |
| KhmerBigramFilter, plain query | 50.6% | 34.2% | 3.4 |
| **KhmerBigramFilter + KhmerQuery** | **63.3%** | **42.3%** | **1.2** |

`KhmerQuery` is an example of how an app can search on top of the filter. It is not part of the Lucene filter. What it accounts for:

- Letters of the two consonant series that sound alike, also as subscripts: ក/គ, ខ/ឃ, ច/ជ, ឆ/ឈ, ដ/ឌ/ត/ទ, ថ/ឋ/ឍ/ធ, ណ/ន, ប/ព, ផ/ភ, ល/ឡ (ចំនេញ for ចំណេញ)
- The subscripts ង and ញ (ខ្ងុំ for ខ្ញុំ)
- ំ for ម with a subscript (សំរាក for សម្រាក)
- ស and ះ at the end (រទេស for រទេះ)
- An extra silent រ at the end (ផ្ញើរ for ផ្ញើ)
- Missing signs such as ់ ័ ៉ ៊, short and long vowels (ិ/ី/ឹ/ឺ, ុ/ូ), and in longer searches any wrong vowel (លអង for លំអង)
- A last word that is not finished

It goes from strict to loose and stops at the first step that finds something: same spelling or sound, then other vowels and
signs, then one or two different clusters. The last step is a guess, so it shows 3 results at most.

The same held-out typos on 1,848 [songs from before 1975](https://huggingface.co/datasets/navinnseab/khmer-song-before-1975),
for the 81 typos whose correct word is in 1 to 10 titles (`scripts/old_songs.py`):

| System | typo finds the song (top 10) | correct spelling finds the song | unrelated results per typo search |
|---|---|---|---|
| ICUTokenizer | 8.6% | 59.5% | 1.5 |
| KhmerBigramFilter, plain query | 32.1% | 83.8% | 0.7 |
| **KhmerBigramFilter + KhmerQuery** | **67.9%** | **95.9%** | 0.7 |

Whole web pages instead of titles: [KSE-Web3K](https://huggingface.co/datasets/Backkh/KSE-Web3K), 3,000 pages and the 293 searches
with a relevant page (`scripts/kse.py`, `KseBench`). Its judgments are "silver", only partly checked by people:

| System | nDCG@10 | recall@10 |
|---|---|---|
| StandardAnalyzer | 0.850 | 77.7% |
| ICUTokenizer | 0.903 | 90.8% |
| **KhmerBigramFilter, plain query** | **0.917** | **94.0%** |
| KhmerBigramFilter + KhmerQuery | 0.717 | 70.2% |

So `KhmerQuery` is for titles and names. For long texts, use the filter with a plain query.

Searches made from Wikipedia titles, 400 of each kind. Right title in the top 10, and unrelated results per search:

| Search | ICUTokenizer | KhmerBigramFilter | + KhmerQuery |
|---|---|---|---|
| random piece of 2-3 clusters | 36.0%, 6.3 | 97.8%, 3.4 | **99.5%, 0.9** |
| part of a sentence | 60.3%, 7.9 | 99.3%, 7.0 | **100%, 0.2** |
| unfinished word | 26.3%, 7.5 | 70.3%, 6.1 | **99.0%, 1.0** |
| one generated typo | 26.0%, 8.0 | 73.8%, 6.6 | **79.0%, 1.8** |

One limit of the filter: a word of one cluster, such as ផ្កា, has no pair. With the default settings only 7-8% of such words
are found, with `outputUnigrams=true` in the index analyzer 95-96%, and with ICUTokenizer 100%. (The words were chosen with
ICU's dictionary, which favours ICU.)

Reproduce the first table with `python3 scripts/typos.py`, `mvn -q compile dependency:build-classpath -Dmdep.outputFile=target/cp.txt`
and `java -cp "target/classes:$(cat target/cp.txt)" khmersearch.PartialBench data/typos/test`. `Demo` is a local search page for your
own list of songs (title, artist, album, separated by tabs).

### Other tools

The same searches with other ways to split Khmer. Each tool splits the titles and the searches, and the rest
is the same: BM25, OR, top 10. Sorted by real typos found.

| Tool | Wikipedia `alias` (3,843) | real typos (447) | typo, right at #1 | typo, unrelated per search |
|---|---|---|---|---|
| NGramTokenizer, 2 letters | 76.9% | 81.7% | 47.9% | 6.9 |
| NGramTokenizer, 3 letters | 75.9% | 70.7% | 40.7% | 6.2 |
| **KhmerBigramFilter + KhmerQuery** | 63.6% | 63.3% | 42.3% | 1.2 |
| **KhmerBigramFilter** | 73.3% | 50.6% | 34.2% | 3.4 |
| Meilisearch splitter (charabia) | 62.2% | 18.6% | 15.0% | 6.7 |
| khmer-tokenizer-core | 67.6% | 16.1% | 13.2% | 6.9 |
| khmer_segmenter | 68.8% | 15.2% | 12.3% | 5.7 |
| khmerns (neural) | 64.1% | 14.3% | 8.3% | 1.6 |
| ICU + Wikimedia reordering | 62.6% | 11.4% | 9.2% | 5.0 |
| ICU | 61.3% | 11.0% | 8.7% | 5.1 |
| chamkho | 66.9% | 11.0% | 8.1% | 6.9 |
| khmer-nltk | 63.4% | 8.5% | 6.0% | 1.2 |
| khmercut | 62.9% | 8.5% | 6.0% | 1.2 |
| Lucene default | 17.7% | 0.0% | 0.0% | 0.0 |

- Lucene's `NGramTokenizer` finds more than `KhmerBigramFilter` on both sets, and shows about twice as many unrelated results on typos.
- `KhmerQuery` finds less than the plain filter on `alias`, because it stops at the closest matches.
- The rules in `KhmerQuery` were written for Khmer typos. The other tools got no extra typo rules.
- This compares how the tools split text, not whole search engines. Meilisearch has its own typo matching, which is not used here.
- ICU + Wikimedia reordering is a rebuild of their method, not their plugin.

Versions: charabia 0.10.0, khmer-nltk 1.6, khmercut 0.2.0, khmer-tokenizer-core at f38eae5,
[khmer_segmenter](https://github.com/Sovichea/khmer_segmenter) at d21973f, khmerns 0.0.4, chamkho at 90ac509. All sets: [data/results-other-tools.md](data/results-other-tools.md).
Rerun with `scripts/other_tools/run.sh` (needs Rust), then `python3 scripts/chart.py`.

### Read the numbers with care

- Some pairs in the typo set are a different word rather than a typo (ភោគផល and ភោគ), so 100% is not possible.

- `alias` is the fairest set: redirects written by Wikipedia editors. Some cannot be solved from text alone.
- The look-alike spelling rules were chosen by a native speaker after looking at patterns in the `alias` set, so the
  gain from those rules (about 0.003) is not measured on unseen data.
- `partial` defines relevance as "title contains the query", which favours n-gram methods.
- In the first table, `typo` and `encoding` errors are generated, not collected from real users.
- Except for KSE-Web3K, the texts are short titles.

## Prior art

- Wikimedia: [reordering analysis](https://www.mediawiki.org/wiki/User:TJones_(WMF)/Notes/Khmer_Reordering_Analysis_Analysis),
  [MIT code](https://github.com/Trey314159/KhmerSyllableReordering) (ported here, see [NOTICE](NOTICE)), deployed as `khmer_syll_reorder` in search-extra.
- Meilisearch: [Khmer segmenter, 2023](https://github.com/meilisearch/charabia/pull/203);
  Thai [issue #385](https://github.com/meilisearch/charabia/issues/385) and [PR #384](https://github.com/meilisearch/charabia/pull/384) address the same defects, using character clusters.
- Lucene: Thai work in 10.6, e.g. [#16721](https://github.com/apache/lucene/issues/16721); [CJK unigrams + bigrams](https://github.com/apache/lucene/issues/5354).
- Typesense: [#228](https://github.com/typesense/typesense/issues/228), open, writing systems without spaces.
- [KSE-Web](https://arxiv.org/abs/2608.21365): on Khmer web documents, character n-gram BM25 (nDCG 0.876) was level with hybrid (0.871) and beat dense retrieval.
- Buoy, Taing and Chenda, [Khmer Word Search](https://arxiv.org/abs/2112.08918) (2021): character order, spellcheckers by letters and by sound, and word embeddings.

## Data and licences

Titles in `data/` come from Khmer Wikipedia dumps, CC BY-SA 4.0. `data/typos/pairs.json` is a copy of seanghay/khmer-spelling-corrections, CC BY-SA 4.0. `data/songs/songs.json` has the titles and singers of navinnseab/khmer-song-before-1975, MIT. The reordering is ported from MIT code, (c) 2021 Trey Jones.

Code, tests and benchmark were written with Claude Code. The spelling rules were decided by a native Khmer speaker.
