package khmersearch;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.regex.*;
import org.apache.lucene.analysis.*;
import org.apache.lucene.analysis.icu.*;
import org.apache.lucene.analysis.icu.segmentation.ICUTokenizer;
import org.apache.lucene.analysis.ngram.NGramTokenFilter;
import org.apache.lucene.analysis.standard.*;
import org.apache.lucene.analysis.tokenattributes.*;

public final class Analyzers {
  private Analyzers() {}

  /** Whole-input rewrite. Offsets are not corrected: benchmark only, a production CharFilter must map them. */
  static Reader rewrite(Reader in, UnaryOperator<String> f) {
    try { java.io.StringWriter w = new java.io.StringWriter(); in.transferTo(w); return new StringReader(f.apply(w.toString())); }
    catch (IOException e) { throw new UncheckedIOException(e); }
  }

  static Analyzer standard() { return new StandardAnalyzer(); }

  static Analyzer icu(UnaryOperator<String> pre) {
    return new Analyzer() {
      @Override protected Reader initReader(String f, Reader r) { return rewrite(r, pre); }
      @Override protected TokenStreamComponents createComponents(String f) {
        Tokenizer t = new ICUTokenizer();
        return new TokenStreamComponents(t, new ICUFoldingless(t));
      }
    };
  }
  /** nfkc_cf normalization only; ICUFoldingFilter would strip Khmer vowels. */
  static final class ICUFoldingless extends FilteringTokenFilter {
    ICUFoldingless(TokenStream in) { super(new ICUNormalizer2Filter(in)); }
    @Override protected boolean accept() { return true; }
  }

  /** Code point trigrams over StandardTokenizer runs. */
  static Analyzer trigram() {
    return new Analyzer() {
      @Override protected TokenStreamComponents createComponents(String f) {
        Tokenizer t = new StandardTokenizer();
        return new TokenStreamComponents(t, new NGramTokenFilter(new LowerCaseFilter(t), 3, 3, true));
      }
    };
  }

  /** Lucene's own NGramTokenizer: pieces of n characters, not across spaces. */
  static Analyzer ngrams(int n) {
    return new Analyzer() {
      @Override protected TokenStreamComponents createComponents(String f) {
        var t = new org.apache.lucene.analysis.ngram.NGramTokenizer(n, n) {
          @Override protected boolean isTokenChar(int c) { return !Character.isWhitespace(c) && c != 0x200b; }
        };
        return new TokenStreamComponents(t, new LowerCaseFilter(t));
      }
    };
  }

  /** Orthographic-cluster n-grams (n = 1..maxN) for Khmer runs, lower-cased words for the rest. */
  static Analyzer clusters(UnaryOperator<String> pre, int maxN) {
    return new Analyzer() {
      @Override protected Reader initReader(String f, Reader r) { return rewrite(r, pre); }
      @Override protected TokenStreamComponents createComponents(String f) {
        return new TokenStreamComponents(new ClusterTokenizer(maxN));
      }
    };
  }

  /** Cluster bigrams only; a run of a single cluster is kept as a unigram. */
  static Analyzer clusterBigrams(UnaryOperator<String> pre) {
    return new Analyzer() {
      @Override protected Reader initReader(String f, Reader r) { return rewrite(r, pre); }
      @Override protected TokenStreamComponents createComponents(String f) {
        return new TokenStreamComponents(new ClusterTokenizer(-2));
      }
    };
  }

  static final class ClusterTokenizer extends Tokenizer {
    private static final Pattern RUN = Pattern.compile("[\u1780-\u17D3\u17DD]+|[\\p{L}\\p{M}\\p{N}&&[^\u1780-\u17FF]]+|[\u17E0-\u17E9]+");
    private final CharTermAttribute term = addAttribute(CharTermAttribute.class);
    private final PositionIncrementAttribute inc = addAttribute(PositionIncrementAttribute.class);
    private final int maxN;
    private Iterator<Map.Entry<String, Integer>> it;
    ClusterTokenizer(int maxN) { this.maxN = maxN; }
    @Override public void reset() throws IOException {
      super.reset();
      java.io.StringWriter w = new java.io.StringWriter(); input.transferTo(w);
      List<Map.Entry<String, Integer>> out = new ArrayList<>();
      Matcher m = RUN.matcher(w.toString());
      while (m.find()) {
        List<String> c = KhmerNormalizer.clusters(m.group());
        if (c.isEmpty()) { out.add(Map.entry(m.group().toLowerCase(Locale.ROOT), 1)); continue; }
        if (maxN < 0) {
          if (c.size() == 1) out.add(Map.entry(c.get(0), 1));
          for (int i = 0; i + 1 < c.size(); i++) out.add(Map.entry(c.get(i) + c.get(i + 1), 1));
          continue;
        }
        for (int i = 0; i < c.size(); i++)
          for (int n = 1; n <= maxN && i + n <= c.size(); n++)
            out.add(Map.entry(String.join("", c.subList(i, i + n)), n == 1 ? 1 : 0));
      }
      it = out.iterator();
    }
    @Override public boolean incrementToken() {
      if (!it.hasNext()) return false;
      clearAttributes();
      var e = it.next();
      term.append(e.getKey()); inc.setPositionIncrement(e.getValue());
      return true;
    }
  }

  static Map<String, Analyzer> all() {
    Map<String, Analyzer> m = new LinkedHashMap<>();
    m.put("standard", standard());
    m.put("icu", icu(s -> s));
    m.put("icu+reorder", icu(KhmerNormalizer::canonical));
    m.put("trigram", trigram());
    m.put("cluster", clusters(KhmerNormalizer::canonical, 2));
    m.put("cluster+fold", clusters(KhmerNormalizer::fold, 2));
    return m;
  }
}
