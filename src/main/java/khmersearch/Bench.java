package khmersearch;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.*;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;

/** Bench docs.tsv(id,title) queries.tsv(qid,query) outDir | Bench --tokens text... */
public final class Bench {
  static List<String> tokens(Analyzer a, String s) throws Exception {
    List<String> r = new ArrayList<>();
    try (TokenStream t = a.tokenStream("t", s)) {
      var c = t.addAttribute(CharTermAttribute.class);
      t.reset(); while (t.incrementToken()) r.add(c.toString()); t.end();
    }
    return r;
  }
  public static void main(String[] a) throws Exception {
    if (a[0].equals("--tokens")) {
      for (var e : Analyzers.all().entrySet())
        for (int i = 1; i < a.length; i++) System.out.println(e.getKey() + "\t" + a[i] + "\t" + String.join(" | ", tokens(e.getValue(), a[i])));
      return;
    }
    if (a[0].equals("--canonical")) {
      for (String l : Files.readAllLines(Path.of(a[1]))) System.out.println(KhmerNormalizer.canonical(l));
      return;
    }
    List<String> docs = Files.readAllLines(Path.of(a[0])), qs = Files.readAllLines(Path.of(a[1]));
    Files.createDirectories(Path.of(a[2]));
    var systems = new LinkedHashMap<String, List<Analyzer>>();
    Analyzers.all().forEach((k, v) -> systems.put(k, List.of(v)));
    systems.put("hybrid", List.of(Analyzers.all().get("icu+reorder"), Analyzers.all().get("cluster+fold"))); // equal weights, untuned
    for (var e : systems.entrySet()) {
      var fields = new HashMap<String, Analyzer>();
      for (int i = 0; i < e.getValue().size(); i++) fields.put("t" + i, e.getValue().get(i));
      var dir = new ByteBuffersDirectory();
      long t0 = System.nanoTime();
      try (var w = new IndexWriter(dir, new IndexWriterConfig(new org.apache.lucene.analysis.miscellaneous.PerFieldAnalyzerWrapper(Analyzers.standard(), fields)))) {
        for (String l : docs) {
          String[] p = l.split("\t", 2);
          var d = new Document();
          d.add(new StoredField("id", p[0])); for (String f : fields.keySet()) d.add(new TextField(f, p[1], Field.Store.NO)); w.addDocument(d);
        }
        w.forceMerge(1);
      }
      long size = 0; for (String f : dir.listAll()) size += dir.fileLength(f);
      long t1 = System.nanoTime();
      try (var r = DirectoryReader.open(dir); var out = new PrintWriter(Path.of(a[2], e.getKey() + ".tsv").toFile(), "UTF-8")) {
        var s = new IndexSearcher(r);
        // Flat OR of terms, so stacked n-grams score as independent BM25 terms rather than synonyms.
        for (String l : qs) {
          String[] p = l.split("\t", 2);
          var b = new BooleanQuery.Builder();
          for (var f : fields.entrySet()) for (String t : new LinkedHashSet<>(tokens(f.getValue(), p[1]))) b.add(new TermQuery(new Term(f.getKey(), t)), BooleanClause.Occur.SHOULD);
          StringBuilder ids = new StringBuilder();
          for (ScoreDoc h : s.search(b.build(), 10).scoreDocs) ids.append(ids.length() > 0 ? " " : "").append(s.storedFields().document(h.doc).get("id"));
          out.println(p[0] + "\t" + ids);
        }
      }
      System.err.printf("%-14s index %.0f ms, %.2f MB, search %.3f ms/query%n", e.getKey(), (t1 - t0) / 1e6, size / 1e6, (System.nanoTime() - t1) / 1e6 / qs.size());
    }
  }
}
