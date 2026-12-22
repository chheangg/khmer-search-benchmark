package khmersearch;

import java.nio.file.*;
import java.util.*;

/**
 * WordQueries docs.tsv out.tsv seed n: real words from titles, as split by ICU's dictionary, which favours ICUTokenizer. Only words
 * that occur in 2 to 10 titles are used, so that they are likely words and a top-10 list can hold every title.
 */
public final class WordQueries {
  public static void main(String[] a) throws Exception {
    var titles = new LinkedHashMap<String, String>(); var where = new TreeMap<String, List<String>>();
    try (var icu = Analyzers.icu(s -> s)) {
      for (String l : Files.readAllLines(Path.of(a[0]))) {
        String[] p = l.split("\t", -1); titles.put(p[0], p[1]);
        for (String w : new TreeSet<>(KhmerQuery.terms(icu, p[1]))) if (w.matches("\\p{IsKhmer}+") && !w.matches(".*[\u17E0-\u17E9].*")) where.computeIfAbsent(w, k -> new ArrayList<>()).add(p[0]);
      }
    }
    var r = new Random(Long.parseLong(a[2])); int n = Integer.parseInt(a[3]); var out = new ArrayList<String>();
    var bySize = new TreeMap<Integer, List<String>>();
    for (var e : where.entrySet()) {
      int size = KhmerNormalizer.clusters(e.getKey()).size(); String w = e.getKey();
      if (size >= 1 && size <= 3 && w.length() > 1 && e.getValue().size() > 1 && titles.values().stream().filter(t -> t.contains(w)).limit(11).count() <= 10) bySize.computeIfAbsent(size, k -> new ArrayList<>()).add(w);
    }
    var all = new ArrayList<String>();
    bySize.forEach((size, words) -> {
      Collections.shuffle(words, r); all.addAll(words);
      for (String w : words.subList(0, Math.min(n, words.size()))) out.add("word, " + size + (size == 1 ? " cluster" : " clusters") + "\t" + w + "\t" + pick(where.get(w), r));
    });
    Collections.shuffle(all, r); int half = 0, bare = 0;
    for (String w : all) {
      var c = KhmerNormalizer.clusters(w); String last = c.get(c.size() - 1), noMarks = w.replaceAll("[\u17C9\u17CA\u17CB]", "");
      if (half < n && c.size() > 1 && last.length() > 1) { out.add("half-typed word\t" + w.substring(0, w.length() - 1 - r.nextInt(last.length() - 1)).replaceAll("\u17D2$", "") + "\t" + pick(where.get(w), r)); half++; }
      if (bare < n && !noMarks.equals(w)) { out.add("word without its marks\t" + noMarks + "\t" + pick(where.get(w), r)); bare++; }
    }
    int mixed = 0;
    for (String w : all) if (mixed < n && w.matches(".*\u17D2[\u1784\u1789].*")) {
      out.add("subscript nyo and ngo mixed up\t" + w.replace("\u17D2\u1784", "\u17D2#").replace("\u17D2\u1789", "\u17D2\u1784").replace("#", "\u1789") + "\t" + pick(where.get(w), r)); mixed++;
    }
    Files.write(Path.of(a[1]), out); System.out.println(out.size() + " searches");
  }
  static String pick(List<String> l, Random r) { return l.get(r.nextInt(l.size())); }
}
