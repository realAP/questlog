package de.realap.questlog.speech;

/** Wo ein Vorlese-Auftrag steht. */
public enum JobStatus {
  /** Wartet darauf, abgeschickt zu werden. */
  QUEUED,
  /** Wird gerade abgeschickt. Steht er beim nächsten Durchlauf noch so, ist er {@link #UNCLEAR}. */
  SENDING,
  /** Bei MOSS angekommen und bezahlt; wird abgefragt und geladen. */
  SUBMITTED,
  /** Die Datei liegt bereit. */
  READY,
  /** Abgelehnt oder bei MOSS fehlgeschlagen. Neu anfordern schickt ihn noch einmal. */
  FAILED,
  /**
   * Womöglich angekommen und bezahlt, aber ohne Auftragsnummer. Wird nicht von selbst wiederholt,
   * damit nichts doppelt kostet.
   */
  UNCLEAR
}
