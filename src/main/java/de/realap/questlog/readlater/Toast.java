package de.realap.questlog.readlater;

import java.util.Map;

/**
 * Eine kurze Rückmeldung nach einer Aktion, auf Wunsch mit einer Aktion wie „Rückgängig“.
 *
 * @param text was passiert ist
 * @param label Beschriftung der Aktion, sonst {@code null}
 * @param url wohin die Aktion schickt; POST, oder GET, wenn {@code fields} leer und {@code link}
 * @param fields Formularfelder für die Aktion
 * @param link ob die Aktion ein einfacher Link ist statt eines Formulars
 */
record Toast(String text, String label, String url, Map<String, String> fields, boolean link) {

  static Toast plain(String text) {
    return new Toast(text, null, null, Map.of(), false);
  }

  static Toast undo(String text, String url, Map<String, String> fields) {
    return new Toast(text, "Rückgängig", url, fields, false);
  }

  static Toast show(String text, String label, String url) {
    return new Toast(text, label, url, Map.of(), true);
  }
}
