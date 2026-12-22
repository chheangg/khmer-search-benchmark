package khmersearch;

import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.*;
import org.apache.lucene.analysis.km.KhmerBigramFilter;
import org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper;
import org.apache.lucene.analysis.standard.StandardTokenizer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.QueryBuilder;

/** BoostBench wiki|songs dir: cluster pairs, plus a second unigram-only field at several boosts. Prints success@10 (@1). */
public final class BoostBench {
  static Analyzer unigrams() {
    return new Analyzer() {
      @Override protected TokenStreamComponents createComponents(String f) {
        var t = new StandardTokenizer();
        return new TokenStreamComponents(t, new KhmerBigramFilter(new LowerCaseFilter(t), true, false));
      }
    };
  }
  public static void main(String[] a) throws Exception {
    boolean wiki = a[0].equals("wiki"); Path in = Path.of(a[1]);
    var an = new PerFieldAnalyzerWrapper(QueryBench.pr(false), Map.of("title1", unigrams()));
    var gold = new HashMap<String, Set<String>>();
    if (wiki) for (String l : Files.readAllLines(in.resolve("qrels.tsv"))) { String[] p = l.split("\t"); gold.put(p[0], Set.of(p[1].split(" "))); }
    var dir = new ByteBuffersDirectory();
    try (var w = new IndexWriter(dir, new IndexWriterConfig(an))) {
      for (String l : Files.readAllLines(in.resolve("docs.tsv"))) {
        String[] p = l.split("\t", -1); var d = new Document(); d.add(new StoredField("id", p[0]));
        d.add(new TextField("title", p[1], Field.Store.NO)); d.add(new TextField("title1", p[1], Field.Store.NO));
        if (!wiki) { d.add(new TextField("artist", p[2], Field.Store.NO)); d.add(new TextField("album", p[3], Field.Store.NO)); }
        w.addDocument(d);
      }
    }
    try (var r = DirectoryReader.open(dir)) {
      var s = new IndexSearcher(r); var qb = new QueryBuilder(an);
      for (float boost : new float[] {0, .1f, .3f, 1}) {
        var c = new LinkedHashMap<String, int[]>(); long t0 = System.nanoTime(); int n = 0;
        for (String l : Files.readAllLines(in.resolve("queries.tsv"))) {
          String[] p = l.split("\t"); String kind = wiki ? p[0].split("-")[0] : p[0];
          Set<String> ok = wiki ? gold.get(p[0]) : Set.of(p[2]); var b = new BooleanQuery.Builder();
          for (String f : wiki ? new String[] {"title"} : new String[] {"title", "artist", "album"}) { Query q = qb.createBooleanQuery(f, p[1]); if (q != null) b.add(q, BooleanClause.Occur.SHOULD); }
          Query u = boost == 0 ? null : qb.createBooleanQuery("title1", p[1]); if (u != null) b.add(new BoostQuery(u, boost), BooleanClause.Occur.SHOULD);
          int rank = 0; var h = s.search(b.build(), 10).scoreDocs;
          for (int i = 0; i < h.length && rank == 0; i++) if (ok.contains(s.storedFields().document(h[i].doc).get("id"))) rank = i + 1;
          int[] z = c.computeIfAbsent(kind, k -> new int[3]); z[0]++; if (rank > 0) z[1]++; if (rank == 1) z[2]++; n++;
        }
        var o = new StringBuilder(); c.forEach((k, z) -> o.append(String.format(" | %s %.1f (%.1f)", k, 100. * z[1] / z[0], 100. * z[2] / z[0])));
        System.out.printf("boost %.1f %.2f ms/query%s%n", boost, (System.nanoTime() - t0) / 1e6 / n, o);
      }
    }
  }
}
