package de.realap.questlog.readlater;

import java.util.List;
import java.util.StringJoiner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Worüber geredet wird: zu einem Artikel sein Text und seine Kurzfassung, übergeordnet die ganze
 * Sammlung in Kurzfassungen. Das ist dasselbe, was in der Mappe steht – nur schickt es hier nicht
 * der Leser von Hand, sondern die App.
 */
@Component
class ChatContext {

  /** So viele Artikel gehen höchstens ins übergeordnete Gespräch. */
  private static final int MAX_ARTICLES = 100;

  private final ReadLaterItemRepository items;

  ChatContext(ReadLaterItemRepository items) {
    this.items = items;
  }

  /** Ohne Artikel: die ganze Sammlung. */
  @Transactional(readOnly = true)
  String about(Long itemId) {
    return itemId == null ? everything() : one(itemId);
  }

  /** „14 Artikel, davon 4 gelesen“ – was im übergeordneten Gespräch mitgeht. */
  @Transactional(readOnly = true)
  String line() {
    List<ReadLaterItem> all = items.findByDeletedAtIsNullOrderBySavedAtDesc();
    long read = all.stream().filter(ReadLaterItem::isRead).count();
    int mit = Math.min(all.size(), MAX_ARTICLES);
    String rest = all.size() > MAX_ARTICLES ? " (von " + all.size() + ")" : "";
    return mit
        + " Artikel"
        + rest
        + ", davon "
        + read
        + " gelesen. Kurzfassungen, keine Volltexte.";
  }

  /**
   * Die ganze Sammlung in einem Stück – Titel, Quelle, Tags, Lesezeit und Kurzfassung, aber ohne
   * Artikeltext. Volltext von hundert Artikeln passt in keinen Prompt; worum es ging, sagt die
   * Kurzfassung, und genau darüber redet man im Übergeordneten.
   */
  private String everything() {
    List<ReadLaterItem> all = items.findByDeletedAtIsNullOrderBySavedAtDesc();
    StringJoiner lines = new StringJoiner("\n");
    lines.add(
        "Die Sammlung des Lesers, das Neueste zuerst. Volltexte sind nicht dabei, nur"
            + " Kurzfassungen.");
    lines.add("");
    all.stream().limit(MAX_ARTICLES).forEach(item -> lines.add(entry(item)));
    if (all.size() > MAX_ARTICLES) {
      lines.add("");
      lines.add("… und " + (all.size() - MAX_ARTICLES) + " ältere, hier nicht aufgeführt.");
    }
    return lines.toString();
  }

  private static String entry(ReadLaterItem item) {
    StringJoiner head = new StringJoiner(", ");
    head.add(ItemView.hostOf(item.getNormalizedUrl()));
    if (item.getReadingMinutes() != null) {
      head.add(item.getReadingMinutes() + " Min");
    }
    if (!item.getTagNames().isEmpty()) {
      head.add("Tags: " + String.join(" ", item.getTagNames()));
    }
    if (item.isRead()) {
      head.add("gelesen");
    }
    String title = item.getTitle() == null ? item.getOpenUrl() : item.getTitle();
    String summary = item.getSummary() == null ? "noch keine Kurzfassung" : item.getSummary();
    return "- „" + title + "“ (" + head + ") — " + summary;
  }

  /** Was die KI über den Artikel wissen muss. Dieselben Angaben wie in der Mappe, für einen. */
  private String one(long itemId) {
    ReadLaterItem item = items.findById(itemId).orElse(null);
    if (item == null) {
      return null;
    }
    StringJoiner lines = new StringJoiner("\n");
    lines.add("Titel: " + (item.getTitle() == null ? item.getOpenUrl() : item.getTitle()));
    lines.add("Adresse: " + item.getOpenUrl());
    if (!item.getTagNames().isEmpty()) {
      lines.add("Tags: " + String.join(", ", item.getTagNames()));
    }
    if (item.getSummary() != null) {
      lines.add("Kurzfassung: " + item.getSummary());
    }
    String text = item.getArticleText();
    if (text != null && !text.isBlank()) {
      lines.add("");
      lines.add("Artikeltext:");
      lines.add(
          text.length() <= Briefing.TEXT_LIMIT
              ? text
              : text.substring(0, Briefing.TEXT_LIMIT) + " […]");
    }
    return lines.toString();
  }
}
