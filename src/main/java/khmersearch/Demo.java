package khmersearch;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.apache.lucene.analysis.*;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.*;
import org.apache.lucene.index.*;
import org.apache.lucene.search.*;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.util.QueryBuilder;

/** Demo songs.tsv [port]: a local search page (title, artist, album) comparing three analyzers. Listens on this computer only. */
public final class Demo {
  static final String[] FIELDS = {"title", "artist", "album"};

  interface Build { TopDocs search(IndexSearcher s, String text) throws Exception; }

  record Engine(IndexSearcher searcher, Build build) {
    String search(String text) throws Exception {
      var out = new StringJoiner(",", "[", "]");
      for (ScoreDoc h : build.search(searcher, text).scoreDocs) {
        var d = searcher.storedFields().document(h.doc); var row = new StringJoiner(",", "[", "]");
        for (String f : FIELDS) row.add(json(d.get(f)));
        out.add(row.toString());
      }
      return out.toString();
    }
  }

  static Build plain(Analyzer a) {
    return (s, text) -> {
      var b = new BooleanQuery.Builder(); var qb = new QueryBuilder(a);
      for (String f : FIELDS) { Query q = qb.createBooleanQuery(f, text); if (q != null) b.add(q, BooleanClause.Occur.SHOULD); }
      return s.search(b.build(), 30);
    };
  }

  static String json(String s) {
    var b = new StringBuilder("\"");
    for (char c : s.toCharArray()) { if (c < 32 || c == '"' || c == '\\' || c == '<') b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
    return b.append('"').toString();
  }

  static Engine engine(Analyzer a, Build build, Collection<String> songs) throws Exception {
    var dir = new ByteBuffersDirectory();
    try (var w = new IndexWriter(dir, new IndexWriterConfig(a))) {
      for (String l : songs) {
        String[] p = l.split("\t", -1); var d = new Document();
        for (int i = 0; i < 3; i++) {
          d.add(new TextField(FIELDS[i], p[i], Field.Store.YES));
          d.add(new TextField(FIELDS[i] + "1", p[i], Field.Store.NO));
          d.add(new TextField(FIELDS[i] + "0", p[i], Field.Store.NO));
          d.add(new TextField(FIELDS[i] + "s", p[i], Field.Store.NO));
        }
        w.addDocument(d);
      }
    }
    return new Engine(new IndexSearcher(DirectoryReader.open(dir)), build);
  }

  public static void main(String[] a) throws Exception {
    var songs = new LinkedHashSet<>(Files.readAllLines(Path.of(a[0])));
    var icu = Analyzers.icu(s -> s); var standard = new StandardAnalyzer();
    var khmer = KhmerQuery.all(FIELDS);
    var engines = new LinkedHashMap<String, Engine>();
    engines.put("khmer", engine(khmer, (s, t) -> KhmerQuery.search(s, t, 30, FIELDS), songs));
    engines.put("icu", engine(icu, plain(icu), songs));
    engines.put("standard", engine(standard, plain(standard), songs));
    byte[] page = Demo.class.getResourceAsStream("/demo.html").readAllBytes();
    int port = a.length > 1 ? Integer.parseInt(a[1]) : 8765;
    var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
    server.createContext("/", x -> {
      byte[] body = page; String type = "text/html; charset=utf-8"; int code = 200;
      if (x.getRequestURI().getPath().equals("/search")) {
        type = "application/json; charset=utf-8"; String raw = x.getRequestURI().getRawQuery();
        String q = raw != null && raw.startsWith("q=") ? URLDecoder.decode(raw.substring(2), StandardCharsets.UTF_8) : "";
        try {
          var out = new StringJoiner(",", "{", "}");
          for (var e : engines.entrySet()) out.add(json(e.getKey()) + ":" + e.getValue().search(q));
          body = out.toString().getBytes(StandardCharsets.UTF_8);
        } catch (Exception e) { code = 500; body = "{}".getBytes(StandardCharsets.UTF_8); e.printStackTrace(); }
      }
      x.getResponseHeaders().set("Content-Type", type);
      x.sendResponseHeaders(code, body.length); x.getResponseBody().write(body); x.close();
    });
    server.start();
    System.out.println(songs.size() + " songs at http://localhost:" + port);
  }
}
