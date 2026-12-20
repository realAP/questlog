package de.realap.questlog.readlater;

import java.io.Serial;

/** Übersetzt Artikeltext ins Deutsche (#91). Heute der KI-Container ({@link ClaudeContainer}). */
@FunctionalInterface
interface Translator {

  /**
   * Was herauskam.
   *
   * @param text der deutsche Abschnitt
   * @param cost was der Durchlauf bei Claude gekostet hat, in Dollar
   */
  record Translated(String text, double cost) {}

  /**
   * Übersetzt einen Abschnitt treu, Absatz für Absatz.
   *
   * @throws ArticleSource.Unavailable wenn der Übersetzer gerade nicht erreichbar ist
   * @throws Failed wenn es an diesem Text scheitert
   */
  Translated translate(String text);

  /** Der Abschnitt ließ sich nicht übersetzen. */
  final class Failed extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    Failed(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
