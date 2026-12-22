package khmersearch;

import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.core.WhitespaceAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;

/**
 * SegBench dir: scores text that other tools have split into words (dir/*.seg, tab-separated) next to Lucene analyzers, all with
 * BM25 and OR. Unrelated: results that contain neither the search text nor, for real typos, the correct word.
 */
public final class SegBench {
  static List<String> split(String line) {
    var out = new ArrayList<String>();
    for (String x : line.split("\t")) { String y = x.replaceAll("[\u200b\\s]+", "").toLowerCase(Locale.ROOT); if (y.codePoints().anyMatch(Character::isLetterOrDigit)) out.add(y); }
    return out;
  }

  public static void main(String[] a) throws Exception {
    Path w = Path.of(a[0]); var meta = Files.readAllLines(w.resolve("meta.tsv")).stream().map(l -> l.split("\t")).toList(); var text = Files.readAllLines(w.resolve("text.txt"));
    var tools = new LinkedHashMap<String, List<List<String>>>(); var lucene = new LinkedHashMap<String, Analyzer>();
    lucene.put("KhmerBigramFilter", KhmerQuery.pairs()); lucene.put("NGramTokenizer, 2 letters", Analyzers.ngrams(2)); lucene.put("NGramTokenizer, 3 letters", Analyzers.ngrams(3));
    lucene.put("ICU + Wikimedia reordering", Analyzers.all().get("icu+reorder")); lucene.put("ICU", Analyzers.all().get("icu")); lucene.put("Lucene default", Analyzers.standard());
    for (var e : lucene.entrySet()) { var l = new ArrayList<List<String>>(); for (String t : text) l.add(KhmerQuery.terms(e.getValue(), t)); tools.put(e.getKey(), l); }
    for (String[] n : new String[][] {{"charabia", "Meilisearch splitter (charabia)"}, {"khmernltk", "khmer-nltk"}, {"khmercut", "khmercut"}, {"ktc", "khmer-tokenizer-core"}, {"viterbi", "khmer_segmenter"}, {"khmerns", "khmerns (neural)"}, {"chamkho", "chamkho"}}) tools.put(n[1], Files.readAllLines(w.resolve(n[0] + ".seg")).stream().map(SegBench::split).toList());
    tools.put("KhmerBigramFilter + KhmerQuery", null);
    var fold = new HashMap<String, String>(); for (int i = 0; i < meta.size(); i++) if (meta.get(i)[0].length() == 1) fold.put(meta.get(i)[1], KhmerNormalizer.fold(text.get(i).replace("\u200b", "")));
    System.out.println("| tool | searches | n | recall@10 | right at #1 | unrelated per search |\n|---|---|---|---|---|---|");
    for (var e : tools.entrySet()) {
      if (a.length > 1 && !e.getKey().equals(a[1])) continue;
      var tok = e.getValue(); var sums = new TreeMap<String, double[]>();
      for (boolean words : new boolean[] {false, true}) { // the correct words are documents only for the real typos
        var dir = new ByteBuffersDirectory();
        try (var iw = new IndexWriter(dir, new IndexWriterConfig(tok == null ? KhmerQuery.all("t") : new WhitespaceAnalyzer()))) {
          for (int i = 0; i < meta.size(); i++) {
            String[] m = meta.get(i); if (!m[0].equals("D") && !(words && m[0].equals("W"))) continue;
            var d = new Document(); d.add(new StoredField("id", m[1]));
            if (tok != null) d.add(new TextField("t", String.join(" ", tok.get(i)), Field.Store.NO)); else for (String x : new String[] {"", "1", "0", "s"}) d.add(new TextField("t" + x, text.get(i), Field.Store.NO));
            iw.addDocument(d);
          }
        }
        try (var r = DirectoryReader.open(dir)) {
          var s = new IndexSearcher(r);
          for (int i = 0; i < meta.size(); i++) {
            String[] m = meta.get(i); if (m[0].length() == 1 || m[0].startsWith("real") != words) continue;
            ScoreDoc[] hits;
            if (tok == null) hits = KhmerQuery.search(s, text.get(i), 10, "t").scoreDocs;
            else { var b = new BooleanQuery.Builder(); int n = 0; for (String t : tok.get(i)) if (n++ < 1000) b.add(new TermQuery(new Term("t", t)), BooleanClause.Occur.SHOULD); hits = s.search(b.build(), 10).scoreDocs; }
            var right = Set.of(m[1].split(" ")); double[] z = sums.computeIfAbsent(m[0], k -> new double[4]); z[0]++; int found = 0; String q = KhmerNormalizer.fold(text.get(i)), word = words ? fold.get(m[1]) : q;
            for (int j = 0; j < hits.length; j++) {
              String id = s.storedFields().document(hits[j].doc).get("id"), all = fold.get(id);
              if (right.contains(id)) { found++; if (j == 0) z[2]++; } else if (!all.contains(q) && !all.contains(word)) z[3]++;
            }
            z[1] += (double) found / Math.min(10, right.size());
          }
        }
      }
      sums.forEach((k, z) -> System.out.printf("| %s | %s | %.0f | %.1f%% | %.1f%% | %.1f |%n", e.getKey(), k, z[0], 100 * z[1] / z[0], 100 * z[2] / z[0], z[3] / z[0]));
    }
  }
}
