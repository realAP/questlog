package de.realap.questlog.readlater;

import java.io.Serial;

/**
 * Fasst einen Artikel in wenigen Sätzen zusammen, immer auf Deutsch. Heute steckt der KI-Container
 * dahinter ({@link ClaudeContainer}); wer ihn austauscht, schreibt nur diese eine Methode neu.
 */
interface Summarizer {

  /**
   * Was herauskam.
   *
   * @param text die Zusammenfassung, ein Absatz
   * @param version Kennung dessen, was sie geschrieben hat (Prompt, Modell); für Rückmeldungen
   * @param cost was der Durchlauf gekostet hat, in Dollar
   */
  record Summary(String text, String version, double cost) {}

  /**
   * Fasst den Artikeltext zusammen.
   *
   * @param prompt eigene Anweisung mit {@code {{TEXT}}} darin, sonst {@code null} für die Fassung
   *     des Dienstes
   * @throws ArticleSource.Unavailable wenn der Dienst gerade nicht erreichbar ist; dann später noch
   *     einmal
   * @throws Failed wenn es an diesem Text scheitert
   */
  Summary summarize(String text, String prompt);

  /**
   * Die Anweisung, mit der der Dienst von sich aus arbeitet. Zum Anzeigen und als Ausgangspunkt.
   *
   * @throws ArticleSource.Unavailable wenn der Dienst gerade nicht erreichbar ist
   */
  String defaultPrompt();

  /** Dieser Text ließ sich nicht zusammenfassen. */
  final class Failed extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    Failed(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
