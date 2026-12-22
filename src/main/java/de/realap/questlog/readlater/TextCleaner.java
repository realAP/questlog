package de.realap.questlog.readlater;

/**
 * Macht aus eingefügtem Rohtext einen lesbaren Artikel: Navigation, Werbung und Bildunterschriften
 * fliegen raus, Absätze bleiben. Gedacht für Seiten, von denen sich der Text nicht holen lässt
 * (Bezahlschranke, Anmeldung, Skript-Seite).
 */
@FunctionalInterface
interface TextCleaner {

  /**
   * Putzt den Rohtext.
   *
   * @param raw was der User eingefügt hat
   * @return der geputzte Artikel
   * @throws ArticleSource.Unavailable wenn der KI-Container gerade nicht kann
   */
  ArticleSource.Article clean(String raw);
}
