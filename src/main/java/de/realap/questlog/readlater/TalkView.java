package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Ein Gespräch, wie die Seite es zeigt: die Beiträge selbst, und für die Übersicht eine Zeile je
 * Artikel mit dem letzten Beitrag.
 */
final class TalkView {

  /** So viel vom letzten Beitrag steht in der Übersicht. */
  private static final int PREVIEW_CHARS = 160;

  private static final long JUST_NOW = 1;
  private static final long HOUR = 60;
  private static final long DAY = 24;

  private TalkView() {}

  /**
   * Ein Beitrag im Verlauf.
   *
   * @param mine ob der Leser ihn geschrieben hat
   * @param text was dasteht; leer, solange die Antwort unterwegs ist
   * @param waiting ob die KI gerade arbeitet
   * @param failed ob keine Antwort kam
   */
  record Bubble(boolean mine, String text, boolean waiting, boolean failed) {}

  /**
   * Eine Zeile in der Übersicht.
   *
   * @param itemId welcher Artikel
   * @param title sein Titel
   * @param last der letzte Beitrag, gekürzt
   * @param when wann zuletzt
   * @param count wie viele Beiträge
   * @param href wohin es geht
   */
  record Line(long itemId, String title, String last, String when, int count, String href) {}

  static List<Bubble> bubbles(List<ChatMessage> messages) {
    return messages.stream().map(TalkView::bubble).toList();
  }

  /** Steht gerade eine Antwort aus? Dann fragt die Seite weiter nach. */
  static boolean waiting(List<ChatMessage> messages) {
    return messages.stream().anyMatch(ChatMessage::isWaiting);
  }

  /**
   * Die Übersicht: ein Gespräch je Artikel, das zuletzt benutzte zuerst.
   *
   * @param recent die jüngsten Beiträge, neueste zuerst
   * @param titles Titel je Artikel; was hier fehlt, ist gelöscht und fällt weg
   */
  static List<Line> lines(List<ChatMessage> recent, Map<Long, String> titles, Clock clock) {
    Map<Long, Long> counts =
        recent.stream()
            .collect(Collectors.groupingBy(ChatMessage::getItemId, Collectors.counting()));
    Set<Long> seen = new LinkedHashSet<>();
    return recent.stream()
        .filter(message -> titles.containsKey(message.getItemId()))
        .filter(message -> seen.add(message.getItemId()))
        .map(last -> line(last, titles, counts, clock))
        .toList();
  }

  private static Bubble bubble(ChatMessage message) {
    return new Bubble(
        ChatMessage.USER.equals(message.getRole()),
        message.getText() == null ? "" : message.getText(),
        message.isWaiting(),
        message.isFailed());
  }

  private static Line line(
      ChatMessage last, Map<Long, String> titles, Map<Long, Long> counts, Clock clock) {
    long itemId = last.getItemId();
    return new Line(
        itemId,
        titles.get(itemId),
        preview(last),
        ago(last.getAskedAt(), clock),
        counts.getOrDefault(itemId, 0L).intValue(),
        ReadLaterRoutes.talk(itemId));
  }

  private static String preview(ChatMessage last) {
    if (last.isFailed()) {
      return "Keine Antwort gekommen.";
    }
    if (last.getText() == null) {
      return "Claude denkt nach …";
    }
    String who = ChatMessage.USER.equals(last.getRole()) ? "Du: " : "Claude: ";
    String text = last.getText().strip().replace('\n', ' ');
    return who + (text.length() <= PREVIEW_CHARS ? text : text.substring(0, PREVIEW_CHARS) + " …");
  }

  /** „vor 2 Std.“ – dieselbe Sprache wie das Alter eines Eintrags. */
  private static String ago(Instant then, Clock clock) {
    long minutes = Duration.between(then, Instant.now(clock)).toMinutes();
    if (minutes < JUST_NOW) {
      return "gerade eben";
    }
    if (minutes < HOUR) {
      return "vor " + minutes + " Min.";
    }
    long hours = minutes / HOUR;
    if (hours < DAY) {
      return "vor " + hours + " Std.";
    }
    long days = hours / DAY;
    return days == JUST_NOW ? "gestern" : "vor " + days + " Tagen";
  }
}
