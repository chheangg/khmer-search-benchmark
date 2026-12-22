package khmersearch;

import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.QueryBuilder;

/** SongBench dir [missesOut]: title, artist and album are separate fields; prints success@1 and @10 per kind of query. */
public final class SongBench {
  public static void main(String[] a) throws Exception {
    var systems = new LinkedHashMap<String, Analyzer[]>();
    var icu = Analyzers.icu(s -> s);
    systems.put("standard", new Analyzer[] {new StandardAnalyzer(), new StandardAnalyzer()});
    systems.put("icu", new Analyzer[] {icu, icu});
    systems.put("khmer", new Analyzer[] {QueryBench.pr(false), QueryBench.pr(false)});
    var qs = Files.readAllLines(Path.of(a[0], "queries.tsv"));
    String[] fields = {"title", "artist", "album"};
    var table = new LinkedHashMap<String, Map<String, int[]>>();
    var misses = new ArrayList<String>();
    for (var e : systems.entrySet()) {
      var dir = new ByteBuffersDirectory();
      try (var w = new IndexWriter(dir, new IndexWriterConfig(e.getValue()[0]))) {
        for (String l : Files.readAllLines(Path.of(a[0], "docs.tsv"))) {
          String[] p = l.split("\t", -1); var d = new Document(); d.add(new StoredField("id", p[0]));
          for (int i = 0; i < 3; i++) d.add(new TextField(fields[i], p[i + 1], Field.Store.YES));
          w.addDocument(d);
        }
      }
      try (var r = DirectoryReader.open(dir)) {
        var s = new IndexSearcher(r); var qb = new QueryBuilder(e.getValue()[1]);
        for (String l : qs) {
          String[] p = l.split("\t"); var b = new BooleanQuery.Builder();
          for (String f : fields) { Query q = qb.createBooleanQuery(f, p[1]); if (q != null) b.add(q, BooleanClause.Occur.SHOULD); }
          int rank = 0; var h = s.search(b.build(), 10).scoreDocs;
          for (int i = 0; i < h.length; i++) if (s.storedFields().document(h[i].doc).get("id").equals(p[2])) { rank = i + 1; break; }
          int[] c = table.computeIfAbsent(p[0], k -> new LinkedHashMap<>()).computeIfAbsent(e.getKey(), k -> new int[3]);
          c[0]++; if (rank == 1) c[1]++; if (rank > 0) c[2]++;
          if (rank == 0 && e.getKey().equals("khmer")) misses.add(l + "\t" + (h.length == 0 ? "-" : s.storedFields().document(h[0].doc).get("title")));
        }
      }
    }
    System.out.println("| search (n) | standard top 10 | icu top 10 | khmer top 10 | khmer #1 |\n|---|---|---|---|---|");
    table.forEach((k, m) -> { int[] x = m.get("standard"), y = m.get("icu"), z = m.get("khmer");
      System.out.printf("| %s (%d) | %.1f%% | %.1f%% | **%.1f%%** | %.1f%% |%n", k, z[0], 100. * x[2] / x[0], 100. * y[2] / y[0], 100. * z[2] / z[0], 100. * z[1] / z[0]); });
    if (a.length > 1) Files.write(Path.of(a[1]), misses);
  }
}
