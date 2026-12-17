package de.realap.questlog.readlater;

/**
 * Was für ein Ding hinter dem Link steckt. Steht nicht in der Datenbank, sondern wird aus der
 * einheitlichen Adresse abgeleitet: {@link LinkAddress} zieht alle YouTube-Formen auf eine
 * zusammen.
 */
enum ItemKind {
  ARTICLE,
  VIDEO;

  private static final String YOUTUBE_WATCH = "https://youtube.com/watch";

  /**
   * Erkennt die Art an der einheitlichen Adresse.
   *
   * @param normalizedUrl die Adresse aus {@link LinkAddress#normalized()}
   * @return {@link #VIDEO} bei YouTube, sonst {@link #ARTICLE}
   */
  static ItemKind from(String normalizedUrl) {
    return normalizedUrl.startsWith(YOUTUBE_WATCH) ? VIDEO : ARTICLE;
  }
}
