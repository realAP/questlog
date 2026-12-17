package de.realap.questlog.readlater;

/** Wo ein Eintrag liegt, solange niemand sucht. */
enum Shelf {
  /** Ungelesen und nicht archiviert: die eigentliche Liste. */
  OPEN,
  /** Lange ungelesen und deshalb beiseitegelegt. */
  ARCHIVE
}
