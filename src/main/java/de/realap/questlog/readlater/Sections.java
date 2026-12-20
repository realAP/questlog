package de.realap.questlog.readlater;

import java.util.ArrayList;
import java.util.List;

/**
 * Teilt einen Artikel für die Übersetzung in Abschnitte aus ganzen Absätzen. Kurze Abschnitte
 * halten jede Antwort klein und machen den Fortschritt sichtbar („Übersetzen 2 von 5“).
 */
final class Sections {

  /** So viele Zeichen höchstens je Abschnitt, außer ein einzelner Absatz ist länger. */
  static final int LIMIT = 6000;

  private Sections() {}

  static List<String> split(String text) {
    List<String> sections = new ArrayList<>();
    StringBuilder current = new StringBuilder(LIMIT + 200);
    for (String paragraph : text.strip().split("\\n\\s*\\n")) {
      String part = paragraph.strip();
      if (part.isEmpty()) {
        continue;
      }
      if (!current.isEmpty() && current.length() + part.length() + 2 > LIMIT) {
        sections.add(current.toString());
        current.setLength(0);
      }
      if (!current.isEmpty()) {
        current.append("\n\n");
      }
      current.append(part);
    }
    if (!current.isEmpty()) {
      sections.add(current.toString());
    }
    return sections;
  }
}
