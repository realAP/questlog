package de.realap.questlog.readlater;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Alles über die Sammlung in einem Stück, zum Weitergeben an eine KI. Heute kopiert der Leser es
 * von Hand in ein Gespräch; später liest eine eingebaute KI dasselbe direkt.
 *
 * <p>Darum ist es eine eigene, stabile Form und nicht einfach die Datenbank: Wer damit arbeitet,
 * braucht Titel, Text, Kurzfassung und die Rückmeldung dazu, nicht Spaltennamen.
 */
@Service
class Briefing {

  /** So viel Artikeltext kommt mit; genug, um über einen Artikel zu reden. */
  static final int TEXT_LIMIT = 6_000;

  /** Steht im Export, damit klar ist, was man vor sich hat. */
  static final String NOTE =
      "Read Later aus Questlog. summaryVersion sind die ersten acht Zeichen des SHA-256 von"
          + " ki/summarize.md, also der Fassung des Prompts, die diese Kurzfassung schrieb."
          + " vote ist GOOD oder BAD, comment die Anmerkung des Lesers. textExcerpt ist der Anfang"
          + " des Artikeltextes, textLength seine volle Länge.";

  private final ReadLaterItemRepository items;
  private final ObjectMapper json =
      JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

  Briefing(ReadLaterItemRepository items) {
    this.items = items;
  }

  /** Die Mappe als lesbares JSON, zum Kopieren. */
  String asJson(Folder folder) {
    return json.writeValueAsString(folder);
  }

  /**
   * Ein Artikel, wie eine KI ihn braucht.
   *
   * @param itemId Kennung in Questlog
   * @param title Titel
   * @param url Adresse
   * @param savedAt wann gespeichert
   * @param language Sprache des Artikels
   * @param tags Schlagwörter
   * @param readingMinutes geschätzte Lesezeit
   * @param read ob gelesen
   * @param summary die Kurzfassung der KI
   * @param summaryVersion welche Fassung des Prompts sie schrieb
   * @param vote „GOOD“, „BAD“ oder nichts
   * @param comment was der Leser dazu angemerkt hat
   * @param textExcerpt Anfang des Artikeltextes
   * @param textLength wie lang der ganze Text ist
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Entry(
      long itemId,
      String title,
      String url,
      Instant savedAt,
      String language,
      List<String> tags,
      Integer readingMinutes,
      boolean read,
      String summary,
      String summaryVersion,
      String vote,
      String comment,
      String textExcerpt,
      Integer textLength) {}

  /**
   * Die ganze Mappe.
   *
   * @param exportedAt wann erstellt
   * @param note wie das hier zu lesen ist
   * @param entries die Artikel, das Neueste zuerst
   */
  record Folder(Instant exportedAt, String note, List<Entry> entries) {}

  /**
   * Alles, was offen in der Liste steht, mit Kurzfassung und Rückmeldung.
   *
   * @param onlyRated nur die Artikel, zu denen eine Rückmeldung vorliegt
   */
  @Transactional(readOnly = true)
  Folder folder(boolean onlyRated, Instant now) {
    List<Entry> entries =
        items.findByDeletedAtIsNullOrderBySavedAtDesc().stream()
            .filter(item -> !onlyRated || item.getSummaryRatedAt() != null)
            .map(Briefing::entry)
            .toList();
    return new Folder(now, NOTE, entries);
  }

  private static Entry entry(ReadLaterItem item) {
    String text = item.getArticleText();
    return new Entry(
        item.getId(),
        item.getTitle(),
        item.getOpenUrl(),
        item.getSavedAt(),
        item.getLanguage(),
        item.getTagNames(),
        item.getReadingMinutes(),
        item.isRead(),
        item.getSummary(),
        item.getSummaryVersion(),
        item.getSummaryVote(),
        item.getSummaryComment(),
        excerpt(text),
        text == null ? null : text.length());
  }

  private static String excerpt(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    return text.length() <= TEXT_LIMIT ? text : text.substring(0, TEXT_LIMIT) + " […]";
  }
}
