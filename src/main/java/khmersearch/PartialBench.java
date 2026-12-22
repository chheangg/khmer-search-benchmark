package khmersearch;

import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.*;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.QueryBuilder;

/** PartialBench dir...: right answer in the top 10 and at #1, and how many of the 10 are unrelated: they contain neither the search text nor,
 * for typos, the correct word (4th column of queries.tsv). Last column: searches without any result. */
public final class PartialBench {
  interface Build { Query of(String text, String[] fields) throws Exception; }

  static Query terms(Analyzer a, String text, String[] fields, boolean prefix) throws java.io.IOException {
    var b = new BooleanQuery.Builder(); var t = KhmerQuery.terms(a, text);
    for (String f : fields) for (int i = 0; i < t.size(); i++) b.add(prefix && i == t.size() - 1
        ? new PrefixQuery(new Term(f, t.get(i)), new MultiTermQuery.TopTermsBlendedFreqScoringRewrite(50)) : new TermQuery(new Term(f, t.get(i))), BooleanClause.Occur.SHOULD);
    return b.build();
  }

  public static void main(String[] a) throws Exception {
    var icu = Analyzers.icu(s -> s); var pairs = KhmerQuery.pairs();
    var both = KhmerQuery.all("f0", "f1", "f2");
    for (String dn : a) {
      List<String> docs = Files.readAllLines(Path.of(dn, "docs.tsv")), qs = Files.readAllLines(Path.of(dn, "queries.tsv"));
      int nf = docs.get(0).split("\t", -1).length - 1; var fields = new String[nf]; for (int i = 0; i < nf; i++) fields[i] = "f" + i;
      var systems = new LinkedHashMap<String, Object[]>();
      systems.put("ICU", new Object[] {icu, (Build) (t, f) -> terms(icu, t, f, false)});
      systems.put("ICU + unfinished last word", new Object[] {icu, (Build) (t, f) -> terms(icu, t, f, true)});
      systems.put("filter (PR default)", new Object[] {pairs, (Build) (t, f) -> terms(pairs, t, f, false)});
      systems.put("filter, outputUnigrams index", new Object[] {QueryBench.pr(true), (Build) (t, f) -> terms(pairs, t, f, false)});
      systems.put("filter, outputUnigrams index + unfinished last pair", new Object[] {QueryBench.pr(true), (Build) (t, f) -> terms(pairs, t, f, true)});
      systems.put("filter + KhmerQuery", new Object[] {both, (Build) (t, f) -> KhmerQuery.build(t, 0, false, true, BooleanClause.Occur.MUST, f)});
      if (Boolean.getBoolean("onlyKhmerQuery")) systems.keySet().removeIf(k -> !k.contains("KhmerQuery"));
      for (var e : systems.entrySet()) {
        var dir = new ByteBuffersDirectory(); boolean two = e.getValue()[0] == both;
        try (var w = new IndexWriter(dir, new IndexWriterConfig((Analyzer) e.getValue()[0]))) {
          for (String l : docs) {
            String[] p = l.split("\t", -1); var d = new Document(); d.add(new StoredField("id", p[0])); var all = new StringBuilder();
            for (int i = 0; i < nf; i++) { d.add(new TextField("f" + i, p[i + 1], Field.Store.NO)); if (two) for (String x : new String[] {"1", "0", "s"}) d.add(new TextField("f" + i + x, p[i + 1], Field.Store.NO)); all.append(p[i + 1]).append('\n'); }
            d.add(new StoredField("all", KhmerNormalizer.fold(all.toString().replace("\u200b", "")))); w.addDocument(d);
          }
        }
        var c = new LinkedHashMap<String, double[]>(); long t0 = System.nanoTime();
        try (var r = DirectoryReader.open(dir)) {
          var s = new IndexSearcher(r);
          for (String l : qs) {
            String[] p = l.split("\t"); var h = (two ? KhmerQuery.search(s, p[1], 10, fields) : s.search(((Build) e.getValue()[1]).of(p[1], fields), 10)).scoreDocs;
            double[] z = c.computeIfAbsent(p[0], k -> new double[5]); z[0]++; if (h.length == 0) z[4]++; String q = KhmerNormalizer.fold(p[1]), right = p.length > 3 ? KhmerNormalizer.fold(p[3]) : null;
            for (int i = 0; i < h.length; i++) {
              var d = s.storedFields().document(h[i].doc);
              if (d.get("id").equals(p[2])) { z[1]++; if (i == 0) z[2]++; } else if (!d.get("all").contains(q) && (right == null || !d.get("all").contains(right))) z[3]++;
            }
          }
        }
        double ms = (System.nanoTime() - t0) / 1e6 / qs.size();
        c.forEach((k, z) -> System.out.printf("| %s | %s | %s | %.1f%% | %.1f%% | %.1f | %.0f%% |%n", dn.replaceAll(".*/", ""), k, e.getKey(), 100 * z[1] / z[0], 100 * z[2] / z[0], z[3] / z[0], 100 * z[4] / z[0]));
        System.out.printf("| time | | %s | %.2f ms per search%n", e.getKey(), ms);
      }
    }
  }
}
