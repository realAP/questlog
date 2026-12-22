package de.realap.questlog.readlater;

/** Wie weit eine Fassung ist. Danach übernimmt das Audio. */
enum VersionStatus {
  /** Wird Abschnitt für Abschnitt übersetzt. */
  TRANSLATING,
  /** Text fertig, Audio angestoßen. */
  READY,
  /** Übersetzen ist mehrmals gescheitert. */
  FAILED
}
