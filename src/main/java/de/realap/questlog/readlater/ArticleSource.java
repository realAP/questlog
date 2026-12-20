package de.realap.questlog.readlater;

import java.io.Serial;

/**
 * Zieht den Artikeltext aus einer Seite, wörtlich und ohne Werbung. Port für #87: Heute steckt der
 * KI-Container dahinter ({@link ClaudeContainer}), später der Wächter.
 */
@FunctionalInterface
interface ArticleSource {

  /**
   * Was herauskam.
   *
   * @param status ob der Text vollständig ist
   * @param text der Artikeltext, Absätze durch Leerzeilen getrennt; leer bei {@link
   *     TextStatus#FAILED}
   * @param language Sprache als ISO-Code, falls erkannt
   * @param note kurzer Hinweis, etwa „Bezahlschranke nach dem Vorspann“
   * @param cost was der Durchlauf bei Claude gekostet hat, in Dollar
   */
  record Article(TextStatus status, String text, String language, String note, double cost) {

    /** Ohne Kosten, etwa wenn gar nicht gefragt wurde. */
    static Article free(TextStatus status, String text, String language, String note) {
      return new Article(status, text, language, note, 0);
    }
  }

  /**
   * Zieht den Text heraus.
   *
   * @throws Unavailable wenn die Quelle gerade nicht erreichbar ist; dann später noch einmal
   */
  Article extract(String url);

  /** Die Quelle ist gerade nicht erreichbar. Der Eintrag bleibt offen. */
  final class Unavailable extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    Unavailable(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
