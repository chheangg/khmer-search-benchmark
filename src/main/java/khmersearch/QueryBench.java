package khmersearch;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.QueryBuilder;

/** Same task as Bench, but queries go through Lucene's QueryBuilder (default OR), as in a real application. */
public final class QueryBench {
  record Sys(String name, Analyzer index, Analyzer query) {}
  /** Uses the filter from the Lucene branch; needs its classes on the classpath. */
  static Analyzer pr(boolean unigrams) {
    return new Analyzer() {
      @Override protected TokenStreamComponents createComponents(String f) {
        var t = new org.apache.lucene.analysis.standard.StandardTokenizer();
        return new TokenStreamComponents(t, new org.apache.lucene.analysis.km.KhmerBigramFilter(
            new org.apache.lucene.analysis.LowerCaseFilter(t), unigrams));
      }
    };
  }
  public static void main(String[] a) throws Exception {
    var uni = Analyzers.clusters(KhmerNormalizer::canonical, 2);
    var bi = Analyzers.clusterBigrams(KhmerNormalizer::canonical);
    var icu = Analyzers.icu(s -> s);
    var systems = List.of(new Sys("standard", Analyzers.standard(), Analyzers.standard()), new Sys("icu", icu, icu),
        new Sys("PR default", pr(false), pr(false)), new Sys("PR unigram index", pr(true), pr(false)), new Sys("bigram", bi, bi), new Sys("uni+bi both sides", uni, uni), new Sys("uni+bi index, bigram query", uni, bi));
    Files.createDirectories(Path.of(a[2]));
    List<String> docs = Files.readAllLines(Path.of(a[0])), qs = Files.readAllLines(Path.of(a[1]));
    for (Sys y : systems) {
      var dir = new ByteBuffersDirectory();
      try (var w = new IndexWriter(dir, new IndexWriterConfig(y.index))) {
        for (String l : docs) {
          String[] p = l.split("\t", 2); var d = new Document();
          d.add(new StoredField("id", p[0])); d.add(new TextField("t", p[1], Field.Store.NO)); w.addDocument(d);
        }
      }
      try (var r = DirectoryReader.open(dir); var out = new PrintWriter(Path.of(a[2], y.name + ".tsv").toFile(), "UTF-8")) {
        var s = new IndexSearcher(r); var qb = new QueryBuilder(y.query);
        for (String l : qs) {
          String[] p = l.split("\t", 2); Query q = qb.createBooleanQuery("t", p[1]); var ids = new StringJoiner(" ");
          if (q != null) for (ScoreDoc h : s.search(q, 10).scoreDocs) ids.add(s.storedFields().document(h.doc).get("id"));
          out.println(p[0] + "\t" + ids);
        }
      }
    }
  }
}
