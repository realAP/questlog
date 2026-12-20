package de.realap.questlog.readlater;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Der herausgezogene Artikeltext für die Leseansicht.
 *
 * @param paragraphs Absätze, wie der KI-Container sie geschnitten hat
 * @param words Anzahl Wörter
 * @param minutes Lesezeit
 * @param partial ob nur ein Teil da ist, etwa vor einer Bezahlschranke
 * @param note Hinweis vom Herausziehen, sonst {@code null}
 * @param language Sprache in Worten, sonst {@code null}
 * @param wordsText Wörter mit Tausenderpunkt, etwa „2.840“
 */
record ArticleView(
    List<String> paragraphs,
    int words,
    Integer minutes,
    boolean partial,
    String note,
    String language,
    String wordsText) {

  static ArticleView from(ReadLaterItem item) {
    String text = item.getArticleText().strip();
    List<String> paragraphs =
        Arrays.stream(text.split("\\n\\s*\\n"))
            .map(String::strip)
            .filter(p -> !p.isEmpty())
            .toList();
    int words = text.split("\\s+").length;
    return new ArticleView(
        paragraphs,
        words,
        item.getReadingMinutes(),
        item.getTextStatus() == TextStatus.PARTIAL,
        item.getTextNote(),
        languageName(item.getLanguage()),
        "%,d".formatted(words).replace(',', '.'));
  }

  private static String languageName(String code) {
    if (code == null) {
      return null;
    }
    String lower = code.toLowerCase(Locale.ROOT);
    if (lower.startsWith("de")) {
      return "Deutsch";
    }
    return lower.startsWith("en") ? "Englisch" : null;
  }
}
