package de.realap.questlog.readlater;

/**
 * Freier Text fürs Log. Adressen kommen vom User, Hinweis und Sprache aus dem KI-Container und
 * damit mittelbar aus der Webseite: Ein Zeilenumbruch darin würde im Log wie eine eigene Zeile
 * aussehen. Hier wird daraus ein Leerzeichen, und zu lang wird abgeschnitten.
 */
final class LogText {

  private static final int MAX = 200;

  private LogText() {}

  static String oneLine(String text) {
    if (text == null) {
      return "–";
    }
    String flat = text.replaceAll("[\\r\\n\\t]+", " ").strip();
    return flat.length() > MAX ? flat.substring(0, MAX) + "…" : flat;
  }
}
