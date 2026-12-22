package de.realap.questlog.readlater;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Ein Eintrag so, wie Liste und Detail ihn zeigen.
 *
 * @param itemId Kennung
 * @param title Titel, notfalls die Adresse
 * @param loading ob der Titel gerade noch geladen wird
 * @param url die gespeicherte Adresse zum Öffnen
 * @param host Domain ohne {@code www.}
 * @param video ob es ein Video ist
 * @param readingTime Lesezeit in Worten, etwa „14 Min“; leer, wenn es keine gibt
 * @param timePending ob die Lesezeit gerade erst ermittelt wird
 * @param age Alter in Worten
 * @param ageShort Alter kurz für die Liste, etwa „3T“
 * @param summary Kurzfassung der KI; leer, solange es keine gibt
 * @param summaryVote „GOOD“, „BAD“ oder leer
 * @param summaryComment Anmerkung dazu, leer wenn keine
 * @param tags Namen der Tags
 * @param hnUrl der Thread auf Hacker News, sonst {@code null}
 * @param read ob gelesen
 * @param archived ob im Archiv
 * @param href wohin der Pfeil der Zeile führt: das Detail
 */
record ItemView(
    long itemId,
    String title,
    boolean loading,
    String url,
    String host,
    boolean video,
    String readingTime,
    boolean timePending,
    String age,
    String ageShort,
    String summary,
    String summaryVote,
    String summaryComment,
    List<String> tags,
    String hnUrl,
    boolean read,
    boolean archived,
    String href) {

  /** So lange gilt ein fehlender Titel als „wird geladen“, danach steht die Adresse da. */
  static final Duration LOADING = Duration.ofMinutes(1);

  static ItemView from(ReadLaterItem item, Clock clock, String href) {
    boolean missing = item.getTitle() == null;
    boolean loading = missing && item.getSavedAt().isAfter(Instant.now(clock).minus(LOADING));
    String title =
        missing ? item.getNormalizedUrl().replaceFirst("^https://", "") : item.getTitle();
    return new ItemView(
        item.getId(),
        title,
        loading,
        item.getOpenUrl(),
        hostOf(item.getNormalizedUrl()),
        item.getKind() == ItemKind.VIDEO,
        item.getReadingMinutes() == null ? "" : item.getReadingMinutes() + " Min",
        pending(item),
        TimeAgo.since(item.getSavedAt(), clock),
        TimeAgo.shortSince(item.getSavedAt(), clock),
        item.getSummary() == null ? "" : item.getSummary(),
        item.getSummaryVote() == null ? "" : item.getSummaryVote(),
        item.getSummaryComment() == null ? "" : item.getSummaryComment(),
        item.getTagNames(),
        item.getHnUrl(),
        item.isRead(),
        item.isArchived(),
        href);
  }

  /** Noch keine Lesezeit, aber eine ist unterwegs: Der Artikeltext wird gerade geholt. */
  private static boolean pending(ReadLaterItem item) {
    return item.getReadingMinutes() == null
        && item.getTextStatus() == null
        && item.getKind() != ItemKind.VIDEO
        && !HackerNews.isThread(item.getOpenUrl());
  }

  private static String hostOf(String url) {
    String host = URI.create(url).getHost();
    return host == null ? url : host;
  }
}
