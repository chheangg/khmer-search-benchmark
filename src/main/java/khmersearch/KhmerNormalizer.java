package khmersearch;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Khmer text normalization for search (not for display).
 * canonical(): port of Trey Jones' KhmerSyllableReorder (MIT, (c) 2021 Trey Jones,
 * https://github.com/Trey314159/KhmerSyllableReordering), as used by Wikimedia.
 * fold(): additional lossy folding for spelling variation.
 */
public final class KhmerNormalizer {
  private static final String BASE = "[\u1780-\u17B3]";
  private static final char COENG = '\u17D2', RO = '\u179A';
  private static final Pattern SYLL = Pattern.compile(
      BASE + "(?:\u17D2+" + BASE + "|[\u17B6-\u17D1\u17DD\u200B-\u200D\u00AD\u2063]+)*");
  private static final Pattern CHUNK = Pattern.compile("\u17D2+" + BASE + "[\u17C9\u17CA]?|.", Pattern.DOTALL);
  /** Orthographic cluster: base + subscripts + signs. */
  private static final Pattern CLUSTER = Pattern.compile(BASE + "(?:\u17D2" + BASE + "|[\u17B4-\u17D1\u17DD])*");

  private KhmerNormalizer() {}

  public static String canonical(String s) {
    s = s.replace("\u17A8", "\u17A7\u1780").replace("\u17A3", "\u17A2").replace("\u17A4", "\u17A2\u17B6")
        .replace("\u17B2", "\u17B1").replace("\u17B4", "").replace("\u17B5", "").replace("\u17DD", "\u17D1")
        .replace("\u17D3", "\u17C6").replace("\u17D8", "\u17D4\u179B\u17D4");
    Matcher m = SYLL.matcher(s);
    StringBuilder out = new StringBuilder();
    while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(syllable(m.group())));
    return m.appendTail(out).toString();
  }

  private static String syllable(String s) {
    if (s.length() < 2) return s;
    List<String> shifter = new ArrayList<>(), robat = new ArrayList<>(), sub = new ArrayList<>(),
        subRo = new ArrayList<>(), vowel = new ArrayList<>(), nonsp = new ArrayList<>(), sp = new ArrayList<>();
    Matcher m = CHUNK.matcher(s.substring(1));
    while (m.find()) {
      String c = m.group();
      char k = c.charAt(0);
      if (k == COENG) {
        c = c.replaceAll("\u17D2+", "\u17D2");
        if (c.length() > 1) (c.charAt(1) == RO ? subRo : sub).add(c);
      } else if (k >= '\u17B6' && k <= '\u17C5') vowel.add(c);
      else if (k == '\u17C9' || k == '\u17CA') shifter.add(c);
      else if (k == '\u17CC') robat.add(c);
      else if (k == '\u17C7' || k == '\u17C8') sp.add(c);
      else if (k >= '\u17C6' && k <= '\u17D1') nonsp.add(c);
      // zero-width characters are dropped
    }
    StringBuilder b = new StringBuilder().append(s.charAt(0));
    String prev = "";
    for (List<String> l : List.of(shifter, robat, sub, subRo, vowel, nonsp, sp))
      for (String c : l) { if (!c.equals(prev)) b.append(c); prev = c; }
    return b.toString().replace("\u17C1\u17B8", "\u17BE").replace("\u17B8\u17C1", "\u17BE")
        .replace("\u17C1\u17B6", "\u17C4");
  }

  /** Lossy: geminate subscripts, silent marks, register shifters, near-homograph vowels and subscripts. */
  public static String fold(String s) {
    s = canonical(s);
    s = s.replaceAll("([\u1780-\u17A2])\u17D2\\1", "$1");        // ច្ច -> ច
    s = s.replaceAll("[\u17C9-\u17D1]", "");                      // shifters and silent marks
    return s.replace('\u17B9', '\u17B7').replace('\u17B8', '\u17B7').replace('\u17BA', '\u17B7') // ឹ ី ឺ -> ិ
        .replace('\u17BC', '\u17BB')                              // ូ -> ុ
        .replace("\u17D2\u178F", "\u17D2\u178A");                 // subscript ត and ដ look identical
  }

  public static List<String> clusters(String run) {
    List<String> r = new ArrayList<>();
    Matcher m = CLUSTER.matcher(run);
    while (m.find()) r.add(m.group());
    return r;
  }
}
