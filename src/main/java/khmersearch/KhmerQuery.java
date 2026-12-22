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
 *   <li>The clusters of the search are close together, spelled the same or sounding the same (see {@link KhmerSound}). Exact
 *       spelling ranks first, and the first field, such as the title, counts most.
 *   <li>The last cluster may be unfinished, so it matches as a prefix.
 *   <li>Every part of the search has to match: a title and a singer, for example.
 *   <li>Only if nothing is found: other vowels and signs, and a silent U+179A at the end. Then a different cluster: none of 1-2
 *       may differ, 1 of 3-5, 2 of more, the lengths that Elasticsearch uses for fuzziness AUTO, counted in clusters. Only the best of those guesses are shown.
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
  /** A different cluster is a guess, so only the best ones are shown. */
  static final int GUESSES = 3;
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

  /** How much may differ: nothing but the sound, then vowels and signs, then a whole cluster. */
  private static final int EXACT = 0, VOWELS = 1, CLUSTER = 2;

  /** Goes from strict to loose, and stops at the first step that finds something. So a guess is never mixed with better results. */
  static TopDocs search(IndexSearcher s, String text, int n, String... fields) throws IOException {
    try {
      return search(s, text, n, true, fields);
    } catch (IllegalStateException e) { // too many clusters start with the last one, so take it as finished
      return search(s, text, n, false, fields);
    }
  }

  private static TopDocs search(IndexSearcher s, String text, int n, boolean typing, String... fields) throws IOException {
    TopDocs hits;
    for (int level = EXACT; level <= CLUSTER; level++) for (boolean split : new boolean[] {false, true}) {
      if (split && !text.strip().matches(".*\\s.*")) continue;
      hits = s.search(build(text, level, split, typing, BooleanClause.Occur.MUST, fields), level == CLUSTER ? Math.min(n, GUESSES) : n);
      if (hits.scoreDocs.length > 0) return hits;
    }
    try (var pairs = pairs(); var singles = singles()) { // a question, for example: its words are not next to each other in the answer
      if (terms(singles, text).size() >= LONG) return s.search(PartialBench.terms(pairs, text, fields, false), n);
    }
    return s.search(build(text, EXACT, true, typing, BooleanClause.Occur.SHOULD, fields), n); // any part of the search
  }

  /** @param split whether the parts between spaces may be in different places, such as a title and a singer
   * @param typing whether the last cluster may be unfinished
   */
  static Query build(String text, int level, boolean split, boolean typing, BooleanClause.Occur occur, String... fields) throws IOException {
    var all = new BooleanQuery.Builder(); var m = RUN.matcher(text); boolean unfinished = typing && !FINISHED.matcher(text).find();
    try (var pairs = pairs(); var singles = singles(); var sound = new KhmerSound()) {
      while (m.find()) {
        boolean khmer = m.group().codePoints().anyMatch(c -> Character.UnicodeScript.of(c) == Character.UnicodeScript.KHMER);
        String[] parts = split && khmer ? m.group().strip().split("\\s+") : new String[] {m.group()};
        for (int k = 0; k < parts.length; k++) {
          String part = parts[k]; boolean open = unfinished && m.end() == text.length() && k == parts.length - 1;
          var one = terms(singles, part); if (one.isEmpty()) continue;
          if (khmer) { var two = terms(pairs, part); var heard = terms(sound, part); all.add(best(fields, f -> khmer(f, one, two, heard, open, level)), occur); }
          else for (int i = 0; i < one.size(); i++) { String t = one.get(i); boolean last = open && i == one.size() - 1; all.add(best(fields, f -> term(f, t, last)), occur); }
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

  private static IntervalsSource prefix(String cluster, int level) {
    var all = level == EXACT ? List.of(cluster) : starts(cluster);
    return Intervals.or(all.stream().map(x -> Intervals.prefix(new BytesRef(x), EXPANSIONS)).toArray(IntervalsSource[]::new));
  }

  private static Query khmer(String field, List<String> one, List<String> two, List<String> heard, boolean open, int level) {
    int n = one.size(), wrong = mistakes(n); var parts = new IntervalsSource[n]; var letters = new IntervalsSource[n];
    for (int i = 0; i < n; i++) {
      boolean last = open && i == n - 1; String c = one.get(i), l = SIGNS.matcher(c).replaceAll(""); if (l.isEmpty()) l = c;
      parts[i] = last ? prefix(c, level) : Intervals.term(c);
      letters[i] = last && l.equals(c) ? prefix(l, EXACT) : Intervals.term(l); // no subscript can follow a vowel
    }
    var sound = sound(field + "s", heard, open, level); var match = new BooleanQuery.Builder().add(sound, BooleanClause.Occur.SHOULD);
    var near = n == 1 ? parts[0] : Intervals.maxwidth(n + wrong, level == CLUSTER ? Intervals.atLeast(n - wrong, parts) : Intervals.ordered(parts));
    match.add(new IntervalQuery(field + "1", near), BooleanClause.Occur.SHOULD);
    if (level >= VOWELS && n > 2) match.add(new IntervalQuery(field + "0", Intervals.phrase(letters)), BooleanClause.Occur.SHOULD);
    var b = new BooleanQuery.Builder().add(new ConstantScoreQuery(match.build()), BooleanClause.Occur.MUST);
    b.add(new BoostQuery(new ConstantScoreQuery(sound), n), BooleanClause.Occur.SHOULD);
    if (n == 1) { // no pairs to rank by
      b.add(new TermQuery(new Term(field + "1", one.get(0))), BooleanClause.Occur.SHOULD);
      if (two.size() == 1) b.add(new TermQuery(new Term(field, two.get(0))), BooleanClause.Occur.SHOULD);
      return b.build();
    }
    for (int i = 0; i < two.size(); i++) b.add(term(field, two.get(i), open && i == two.size() - 1), BooleanClause.Occur.SHOULD);
    b.add(constant(field + "1", Intervals.phrase(parts), 1), BooleanClause.Occur.SHOULD);
    if (level >= VOWELS && wrong > 0) b.add(constant(field + "0", Intervals.phrase(letters), 2 * n), BooleanClause.Occur.SHOULD);
    var exact = new IntervalsSource[two.size()];
    for (int i = 0; i < exact.length; i++) exact[i] = open && i == exact.length - 1 ? Intervals.prefix(new BytesRef(two.get(i)), EXPANSIONS) : Intervals.term(two.get(i));
    b.add(constant(field, Intervals.phrase(exact), 2 * n), BooleanClause.Occur.SHOULD);
    return b.build();
  }

  /** The clusters in order, as they sound. Not for very short searches: too many words would match. */
  private static Query sound(String field, List<String> c, boolean open, int level) {
    if (level >= VOWELS && c.size() > 1 && c.get(c.size() - 1).equals("\u179A")) { c = c.subList(0, c.size() - 1); open = false; }
    if (String.join("", c).length() < 3) return new MatchNoDocsQuery();
    var p = new IntervalsSource[c.size()];
    for (int i = 0; i < p.length; i++) p[i] = open && i == p.length - 1 ? prefix(c.get(i), level) : Intervals.term(c.get(i));
    return new IntervalQuery(field, Intervals.phrase(p));
  }

  private static Query constant(String field, IntervalsSource source, float score) {
    return new BoostQuery(new ConstantScoreQuery(new IntervalQuery(field, source)), score);
  }

  private KhmerQuery() {}
}
