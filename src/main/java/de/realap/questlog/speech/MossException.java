package de.realap.questlog.speech;

import java.io.Serial;

/**
 * Ein Aufruf an MOSS ist schiefgegangen.
 *
 * <p>Wichtig ist, ob der Auftrag womöglich angekommen ist: MOSS rechnet nach Zeichen ab, auch wenn
 * die Antwort unterwegs verloren geht. Dann darf er nicht einfach noch einmal geschickt werden.
 */
final class MossException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  /** Wie es nach dem Fehler weitergeht. */
  enum Kind {
    /** Kam sicher nicht an oder kostet nichts: später noch einmal. */
    RETRY,
    /** Kam womöglich an und wurde bezahlt: nicht noch einmal schicken. */
    MAYBE_BILLED,
    /** Abgelehnt oder fehlgeschlagen: aufgeben. */
    FAILED
  }

  private final Kind kind;

  MossException(Kind kind, String message) {
    super(message);
    this.kind = kind;
  }

  MossException(Kind kind, String message, Throwable cause) {
    super(message, cause);
    this.kind = kind;
  }

  Kind getKind() {
    return kind;
  }
}
