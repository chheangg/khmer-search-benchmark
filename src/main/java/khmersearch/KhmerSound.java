package khmersearch;

import java.io.Reader;
import org.apache.lucene.analysis.*;
import org.apache.lucene.analysis.charfilter.*;
import org.apache.lucene.analysis.km.KhmerBigramFilter;
import org.apache.lucene.analysis.standard.StandardTokenizer;

/**
 * Clusters written the way they sound, for finding misspelled words. Khmer has two series of consonants, with an "or" and an "oh"
 * vowel, and people mix up the two letters of a pair, also as subscripts. Different words can sound the same, so rank these
 * matches below the exact ones.
 */
final class KhmerSound extends Analyzer {
  /** Each group is written as its first letter. */
  private static final String[] SAME = {
    "\u1780\u1782", "\u1781\u1783", "\u1785\u1787", "\u1786\u1788", // k, kh, ch, chh
    "\u178A\u178C\u178F\u1791", "\u1790\u178B\u178D\u1792", // d and t, th
    "\u1793\u178E", "\u1794\u1796", "\u1795\u1797", "\u179B\u17A1", // n, b and p, ph, l
    "\u17B7\u17B8\u17B9\u17BA", "\u17BB\u17BC", // short and long i, y and u
    "\u17AE\u17AD", "\u17B1\u17AA\u17B2\u17B3", // independent vowels that look alike
  };
  private static final NormalizeCharMap MAP;

  static {
    var b = new NormalizeCharMap.Builder();
    for (String s : SAME) for (int i = 1; i < s.length(); i++) b.add(s.substring(i, i + 1), s.substring(0, 1));
    b.add("\u17D2\u1784", "\u17D2\u1789"); // subscript ngo and nyo
    b.add("\u17C6", "\u1798"); b.add("\u1798\u17D2", "\u1798"); // the sign for m, and m with a subscript
    for (char c = '\u17C8'; c <= '\u17D1'; c++) b.add(String.valueOf(c), ""); // signs that are often left out
    b.add("\u17C7", "\u179F"); // both are an h sound at the end
    MAP = b.build();
  }

  @Override protected Reader initReader(String field, Reader in) { return new MappingCharFilter(MAP, in); }

  @Override protected TokenStreamComponents createComponents(String field) {
    var t = new StandardTokenizer(); return new TokenStreamComponents(t, new KhmerBigramFilter(new LowerCaseFilter(t), true, false));
  }
}
