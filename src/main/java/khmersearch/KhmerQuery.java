package khmersearch;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;
import java.util.regex.*;
import org.apache.lucene.analysis.*;
import org.apache.lucene.analysis.km.KhmerBigramFilter;
import org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper;
import org.apache.lucene.analysis.pattern.PatternReplaceFilter;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.index.Term;
import org.apache.lucene.queries.intervals.*;
import org.apache.lucene.search.*;
import org.apache.lucene.util.BytesRef;

/**
 * For titles and names, not for long texts. One rule set for whole words, parts of a sentence and unfinished words. Each field is indexed four times: cluster pairs (name),
 * single clusters without marks (name + "1"), only the letters of each cluster, without vowels and signs (name + "0"), and
 * clusters as they sound (name + "s", see {@link KhmerSound}).
 *
 * <ul>
 *   <li>A result needs the clusters of the search close together. 0 may be wrong of 1-2 clusters, 1 of 3-5, 2 of more: the
 *       lengths that Elasticsearch uses for fuzziness AUTO, counted in clusters.
 *   <li>At first only vowels and signs may be wrong. A different cluster is only allowed if nothing else is found.
 *   <li>The last cluster may be unfinished, so it matches as a prefix.
 *   <li>Marks such as U+17C9 and U+17CA are ignored for matching, but not for ranking.
 *   <li>A wrong or missing vowel is a smaller mistake than a missing cluster: results with all the letters in order come first.
 *   <li>Words that sound the same are found too, but come after the exact ones. A silent U+179A at the end may be left out.
 *   <li>The first field, such as the title, counts most.
 *   <li>Ranking: matching pairs, and more if the whole search occurs in order without a gap, most of all with the same marks.
 * </ul>
 */
public final class KhmerQuery {
  static final Pattern MARKS = Pattern.compile("[\u17C9-\u17D1]");
  static final Pattern SIGNS = Pattern.compile("[\u17B4-\u17D1\u17DD]");
  static final Pattern RUN = Pattern.compile("[\\p{IsKhmer}\u200b\\s]*\\p{IsKhmer}[\\p{IsKhmer}\u200b\\s]*|[^\\p{IsKhmer}]+");
  /** A space, or a sign that is only written at the end of a cluster, such as U+17CB. */
  static final Pattern FINISHED = Pattern.compile("[\\s\u200b\u17C6-\u17C8\u17CB-\u17D1]$");
  /** The subscripts of nyo and ngo are often mixed up, as in U+1781 U+17D2 U+1784. They also make different words, so the exact one ranks first. */
  static final Pattern NYO = Pattern.compile("\u17D2\u1784");
  /** From this many clusters on, a search may be a sentence, whose words can be anywhere in a text. */
  static final int LONG = 6;
  static final int EXPANSIONS = 1024;

  /** For searching. */
  static Analyzer pairs() { return analyzer(false, true, null); }
  /** For indexing: as in LUCENE-4286 for Chinese and Japanese, index single clusters and pairs, search with pairs. */
  static Analyzer index() { return analyzer(true, true, null); }
  static Analyzer singles() { return analyzer(true, false, MARKS); }
  static Analyzer letters() { return analyzer(true, false, SIGNS); }

  static Analyzer all(String... fields) {
    var m = new HashMap<String, Analyzer>(); var one = singles(); var letters = letters(); var sound = new KhmerSound();
    for (String f : fields) { m.put(f + "1", one); m.put(f + "0", letters); m.put(f + "s", sound); }
    return new PerFieldAnalyzerWrapper(index(), m);
  }

  private static Analyzer analyzer(boolean single, boolean pair, Pattern drop) {
    return new Analyzer() {
      @Override protected TokenStreamComponents createComponents(String f) {
        var t = new StandardTokenizer(); TokenStream s = new KhmerBigramFilter(new LowerCaseFilter(t), single, pair);
        return new TokenStreamComponents(t, drop != null ? new PatternReplaceFilter(new PatternReplaceFilter(s, drop, "", true), NYO, "\u17D2\u1789", true) : s);
      }
    };
  }

  static List<String> terms(Analyzer a, String text) throws IOException {
    var out = new ArrayList<String>();
    try (var s = a.tokenStream("", text)) {
      var c = s.addAttribute(CharTermAttribute.class); s.reset();
      while (s.incrementToken()) if (c.length() > 0) out.add(c.toString());
      s.end();
    }
    return out;
  }

  /** What an unfinished cluster can become. Some vowels are typed in two steps, and the first step looks like another vowel. */
  static List<String> starts(String cluster) {
    var out = new ArrayList<>(List.of(cluster)); String base = cluster.substring(0, cluster.length() - 1);
    if (cluster.endsWith("\u17C1")) out.addAll(List.of(base + "\u17C4", base + "\u17BE"));
    if (cluster.endsWith("\u17BB")) for (char v : "\u17B7\u17B8\u17BA\u17BE".toCharArray()) out.add(base + v);
    return out;
  }

  static int mistakes(int clusters) { return clusters <= 2 ? 0 : clusters <= 5 ? 1 : 2; }

  /** Strict rules first. Only if they find nothing, a cluster may be a different one. */
  static TopDocs search(IndexSearcher s, String text, int n, String... fields) throws IOException {
    var hits = s.search(build(text, false, fields), n);
    if (hits.scoreDocs.length == 0) hits = s.search(build(text, true, fields), n);
    if (hits.scoreDocs.length > 0) return hits;
    try (var pairs = pairs(); var singles = singles()) { // a question, for example: its words are not next to each other in the answer
      return terms(singles, text).size() < LONG ? hits : s.search(PartialBench.terms(pairs, text, fields, false), n);
    }
  }

  static Query build(String text, boolean loose, String... fields) throws IOException {
    var all = new BooleanQuery.Builder(); var m = RUN.matcher(text);
    try (var pairs = pairs(); var singles = singles(); var sound = new KhmerSound()) {
      while (m.find()) {
        boolean open = m.end() == text.length() && !FINISHED.matcher(text).find();
        boolean khmer = m.group().codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.KHMER);
        var one = terms(singles, m.group()); if (one.isEmpty()) continue;
        var two = terms(pairs, m.group());
        var heard = terms(sound, m.group());
        if (khmer) all.add(best(fields, f -> khmer(f, one, two, heard, open, loose)), BooleanClause.Occur.SHOULD);
        else for (int i = 0; i < one.size(); i++) {
          String t = one.get(i); boolean last = open && i == one.size() - 1;
          all.add(best(fields, f -> term(f, t, last)), BooleanClause.Occur.SHOULD);
        }
      }
    }
    return all.build();
  }

  /** The best field counts, not the sum, so the same words in an album name do not add to a title. The first field counts most. */
  private static Query best(String[] fields, Function<String, Query> q) {
    var l = new ArrayList<Query>();
    for (int i = 0; i < fields.length; i++) l.add(i == 0 ? new BoostQuery(q.apply(fields[i]), 3) : q.apply(fields[i]));
    return new DisjunctionMaxQuery(l, 0);
  }

  private static Query term(String field, String text, boolean open) {
    var t = new Term(field, text);
    return open ? new PrefixQuery(t, new MultiTermQuery.TopTermsBlendedFreqScoringRewrite(50)) : new TermQuery(t);
  }

  private static Query khmer(String field, List<String> one, List<String> two, List<String> heard, boolean open, boolean loose) {
    int n = one.size(), wrong = mistakes(n); var parts = new IntervalsSource[n];
    for (int i = 0; i < n; i++) parts[i] = open && i == n - 1
        ? Intervals.or(starts(one.get(i)).stream().map(s -> Intervals.prefix(new BytesRef(s), EXPANSIONS)).toArray(IntervalsSource[]::new))
        : Intervals.term(one.get(i));
    var letters = new IntervalsSource[n];
    for (int i = 0; i < n; i++) {
      String l = SIGNS.matcher(one.get(i)).replaceAll(""); if (l.isEmpty()) l = one.get(i);
      letters[i] = open && i == n - 1 ? Intervals.prefix(new BytesRef(l), EXPANSIONS) : Intervals.term(l);
    }
    var near = n == 1 ? parts[0] : Intervals.maxwidth(n + wrong, wrong == 0 ? Intervals.ordered(parts) : Intervals.atLeast(n - wrong, parts));
    var sound = sound(field + "s", heard, open);
    var b = new BooleanQuery.Builder().add(new ConstantScoreQuery(new BooleanQuery.Builder().add(sound, BooleanClause.Occur.SHOULD).add(!loose && n > 2 ? new BooleanQuery.Builder().add(new IntervalQuery(field + "1", Intervals.maxwidth(n + wrong, Intervals.ordered(parts))), BooleanClause.Occur.SHOULD)
        .add(new IntervalQuery(field + "0", Intervals.phrase(letters)), BooleanClause.Occur.SHOULD).build() : new IntervalQuery(field + "1", near), BooleanClause.Occur.SHOULD).build()), BooleanClause.Occur.MUST);
    b.add(new BoostQuery(new ConstantScoreQuery(sound), n), BooleanClause.Occur.SHOULD);
    if (n == 1) { // no pairs to rank by
      b.add(new TermQuery(new Term(field + "1", one.get(0))), BooleanClause.Occur.SHOULD);
      if (two.size() == 1) b.add(new TermQuery(new Term(field, two.get(0))), BooleanClause.Occur.SHOULD);
      return b.build();
    }
    for (int i = 0; i < two.size(); i++) b.add(term(field, two.get(i), open && i == two.size() - 1), BooleanClause.Occur.SHOULD);
    b.add(constant(field + "1", Intervals.phrase(parts), 1), BooleanClause.Occur.SHOULD);
    if (wrong > 0) b.add(constant(field + "0", Intervals.phrase(letters), 2 * n), BooleanClause.Occur.SHOULD);
    var exact = new IntervalsSource[two.size()];
    for (int i = 0; i < exact.length; i++) exact[i] = open && i == exact.length - 1 ? Intervals.prefix(new BytesRef(two.get(i)), EXPANSIONS) : Intervals.term(two.get(i));
    b.add(constant(field, Intervals.phrase(exact), 2 * n), BooleanClause.Occur.SHOULD);
    return b.build();
  }

  /** The clusters in order, as they sound. Not for very short searches: too many words would match. */
  private static Query sound(String field, List<String> c, boolean open) {
    if (c.size() > 1 && c.get(c.size() - 1).equals("\u179A")) { c = c.subList(0, c.size() - 1); open = false; }
    if (String.join("", c).length() < 3) return new MatchNoDocsQuery();
    var p = new IntervalsSource[c.size()];
    for (int i = 0; i < p.length; i++) p[i] = open && i == p.length - 1
        ? Intervals.or(starts(c.get(i)).stream().map(s -> Intervals.prefix(new BytesRef(s), EXPANSIONS)).toArray(IntervalsSource[]::new)) : Intervals.term(c.get(i));
    return new IntervalQuery(field, Intervals.phrase(p));
  }

  private static Query constant(String field, IntervalsSource source, float score) {
    return new BoostQuery(new ConstantScoreQuery(new IntervalQuery(field, source)), score);
  }

  private KhmerQuery() {}
}
