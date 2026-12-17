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
 * @param age Alter in Worten
 * @param tags Namen der Tags
 * @param comments Kommentare auf Hacker News, sonst {@code null}
 * @param hnUrl der Thread auf Hacker News, sonst {@code null}
 * @param read ob gelesen
 * @param archived ob im Archiv
 * @param href wohin ein Tipp auf die Zeile führt
 */
record ItemView(
    long itemId,
    String title,
    boolean loading,
    String url,
    String host,
    boolean video,
    String age,
    List<String> tags,
    Integer comments,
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
        TimeAgo.since(item.getSavedAt(), clock),
        item.getTagNames(),
        item.getHnUrl() == null ? null : item.getHnComments(),
        item.getHnUrl(),
        item.isRead(),
        item.isArchived(),
        href);
  }

  private static String hostOf(String url) {
    String host = URI.create(url).getHost();
    return host == null ? url : host;
  }
}
