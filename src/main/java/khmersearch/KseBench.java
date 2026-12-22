package khmersearch;

import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;

/** KseBench dir: whole web pages (title, text) with graded judgments. Mean nDCG@10 and recall@10 per kind of search. */
public final class KseBench {
  interface Search { TopDocs of(IndexSearcher s, String q) throws Exception; }

  public static void main(String[] a) throws Exception {
    var docs = Files.readAllLines(Path.of(a[0], "docs.tsv")); var qs = Files.readAllLines(Path.of(a[0], "queries.tsv")); String[] f = {"f0", "f1"};
    var icu = Analyzers.icu(s -> s); var std = Analyzers.standard(); var pairs = KhmerQuery.pairs(); var systems = new LinkedHashMap<String, Object[]>();
    systems.put("StandardAnalyzer", new Object[] {std, (Search) (s, q) -> s.search(PartialBench.terms(std, q, f, false), 10)});
    systems.put("ICU", new Object[] {icu, (Search) (s, q) -> s.search(PartialBench.terms(icu, q, f, false), 10)});
    systems.put("filter (PR default)", new Object[] {pairs, (Search) (s, q) -> s.search(PartialBench.terms(pairs, q, f, false), 10)});
    systems.put("filter, outputUnigrams index", new Object[] {KhmerQuery.index(), (Search) (s, q) -> s.search(PartialBench.terms(pairs, q, f, false), 10)});
    systems.put("filter + KhmerQuery", new Object[] {KhmerQuery.all(f), (Search) (s, q) -> KhmerQuery.search(s, q, 10, f)});
    systems.entrySet().parallelStream().map(e -> { try { return run(e.getKey(), (Analyzer) e.getValue()[0], (Search) e.getValue()[1], docs, qs); } catch (Exception x) { throw new RuntimeException(e.getKey(), x); } }).forEachOrdered(System.out::print);
  }

  static String run(String name, Analyzer an, Search search, List<String> docs, List<String> qs) throws Exception {
    var dir = new ByteBuffersDirectory(); boolean more = name.contains("KhmerQuery");
    try (var w = new IndexWriter(dir, new IndexWriterConfig(an))) {
      for (String l : docs) {
        String[] p = l.split("\t", -1); var d = new Document(); d.add(new StoredField("id", p[0]));
        for (int i = 0; i < 2; i++) for (String x : more ? new String[] {"", "1", "0", "s"} : new String[] {""}) d.add(new TextField("f" + i + x, p[i + 1], Field.Store.NO));
        w.addDocument(d);
      }
    }
    var sums = new TreeMap<String, double[]>();
    try (var r = DirectoryReader.open(dir)) {
      var s = new IndexSearcher(r);
      for (String l : qs) {
        String[] p = l.split("\t", -1); if (p[2].isEmpty()) continue;
        var rel = new HashMap<String, Integer>(); for (String x : p[2].split(",")) { int g = Integer.parseInt(x.split(":")[1]); if (g > 0) rel.put(x.split(":")[0], g); }
        if (rel.isEmpty()) continue;
        var h = search.of(s, p[1]).scoreDocs; double dcg = 0, ideal = 0, hit = 0;
        for (int i = 0; i < h.length; i++) { int g = rel.getOrDefault(s.storedFields().document(h[i].doc).get("id"), 0); if (g > 0) hit++; dcg += (Math.pow(2, g) - 1) / (Math.log(i + 2) / Math.log(2)); }
        var best = rel.values().stream().sorted(Comparator.reverseOrder()).limit(10).toList(); for (int i = 0; i < best.size(); i++) ideal += (Math.pow(2, best.get(i)) - 1) / (Math.log(i + 2) / Math.log(2));
        for (String k : List.of(p[0], "~all")) { double[] z = sums.computeIfAbsent(k, x -> new double[4]); z[0]++; z[1] += dcg / ideal; z[2] += hit / Math.min(10, rel.size()); if (h.length == 0) z[3]++; }
      }
    }
    var b = new StringBuilder(); sums.forEach((k, z) -> b.append(String.format("| %s | %s | %.0f | %.3f | %.1f%% | %.0f%% |%n", name, k, z[0], z[1] / z[0], 100 * z[2] / z[0], 100 * z[3] / z[0]))); return b.toString();
  }
}
