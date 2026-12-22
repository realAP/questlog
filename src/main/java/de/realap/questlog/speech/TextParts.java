package de.realap.questlog.speech;

import java.util.ArrayList;
import java.util.List;

/**
 * Teilt einen langen Text in Stücke, die MOSS am Stück annimmt. Ein Artikel von 20 Minuten hat
 * leicht 30.000 Zeichen, ein Auftrag darf aber nur ein paar tausend haben.
 *
 * <p>Geschnitten wird dort, wo es nicht auffällt: zuerst zwischen Absätzen, dann zwischen Sätzen,
 * dann zwischen Wörtern. Erst wenn gar nichts davon geht, mitten im Wort.
 */
final class TextParts {

  private static final int MIN_LIMIT = 1;

  private TextParts() {}

  /** Die Stücke in der Reihenfolge des Textes; zusammengesetzt ergeben sie ihn wieder. */
  static List<String> split(String text, int limit) {
    if (limit < MIN_LIMIT) {
      throw new IllegalArgumentException("Ein Stück braucht mindestens ein Zeichen");
    }
    List<String> parts = new ArrayList<>();
    String rest = text;
    while (rest.length() > limit) {
      int cut = cut(rest, limit);
      parts.add(rest.substring(0, cut).strip());
      rest = rest.substring(cut).stripLeading();
    }
    if (!rest.isBlank()) {
      parts.add(rest.strip());
    }
    return parts.isEmpty() ? List.of(text) : List.copyOf(parts);
  }

  /** Die beste Schnittstelle innerhalb der erlaubten Länge. */
  private static int cut(String text, int limit) {
    String head = text.substring(0, limit);
    int paragraph = head.lastIndexOf("\n\n");
    if (paragraph > 0) {
      return paragraph + 2;
    }
    int sentence = lastSentenceEnd(head);
    if (sentence > 0) {
      return sentence;
    }
    int space = head.lastIndexOf(' ');
    return space > 0 ? space + 1 : limit;
  }

  /** Hinter dem letzten Satzzeichen, auf das ein Leerzeichen folgt. */
  private static int lastSentenceEnd(String head) {
    for (int i = head.length() - 1; i > 0; i--) {
      char sign = head.charAt(i - 1);
      if ((sign == '.' || sign == '!' || sign == '?' || sign == ':') && isBlank(head.charAt(i))) {
        return i + 1;
      }
    }
    return -1;
  }

  private static boolean isBlank(char letter) {
    return letter == ' ' || letter == '\n' || letter == '\t';
  }
}
