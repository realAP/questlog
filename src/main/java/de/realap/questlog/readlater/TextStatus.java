package de.realap.questlog.readlater;

/** Wie es um den herausgezogenen Artikeltext eines Eintrags steht. */
enum TextStatus {
  /** Vollständig. */
  COMPLETE,
  /** Nur der freie Teil, etwa vor einer Bezahlschranke. */
  PARTIAL,
  /** Kein Artikel zu bekommen. */
  FAILED,
  /** Gar nicht versucht, etwa bei Videos. */
  SKIPPED;

  /** Wie der KI-Container es nennt. */
  static TextStatus fromContainer(String status) {
    return switch (status == null ? "" : status) {
      case "ok" -> COMPLETE;
      case "partial" -> PARTIAL;
      default -> FAILED;
    };
  }
}
