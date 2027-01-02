package de.realap.questlog.readlater;

import java.io.Serial;
import java.util.List;

/**
 * Beantwortet eine Frage zu einem Artikel. Ohne Sitzung: Wer fragt, schickt den bisherigen Verlauf
 * mit. Heute steckt der KI-Container dahinter ({@link ClaudeContainer}).
 */
@SuppressWarnings("PMD.ImplicitFunctionalInterface") // Eine Rolle, kein Lambda-Ziel.
interface ChatPartner {

  /**
   * Ein Beitrag im Gespräch.
   *
   * @param role „user“ oder „ki“
   * @param text was gesagt wurde
   */
  record Turn(String role, String text) {}

  /**
   * Was herauskam.
   *
   * @param text die Antwort
   * @param cost was der Durchlauf gekostet hat, in Dollar
   */
  record Answer(String text, double cost) {}

  /**
   * Antwortet auf den letzten Beitrag.
   *
   * @param context Artikel, Kurzfassung und was sonst zu wissen ist
   * @param conversation der Verlauf, ältester Beitrag zuerst
   * @throws ArticleSource.Unavailable wenn der Dienst gerade nicht erreichbar ist
   * @throws Failed wenn die Antwort ausbleibt
   */
  Answer answer(String context, List<Turn> conversation);

  /**
   * Wonach gerade gesucht wird, oder {@code null}. Nur zum Anzeigen, während die Antwort unterwegs
   * ist – wer nichts darüber weiß, sagt nichts.
   */
  default String searching() {
    return null;
  }

  /** Auf diese Frage kam keine Antwort. */
  final class Failed extends RuntimeException {

    @Serial private static final long serialVersionUID = 1L;

    Failed(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
