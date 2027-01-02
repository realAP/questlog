package de.realap.questlog.readlater;

/** Die Adressen von Read Later. */
final class ReadLaterRoutes {

  static final String LIST = "/read-later";
  static final String ARCHIVE = LIST + "/archiv";
  static final String READ = LIST + "/gelesen";
  static final String MORE = LIST + "/mehr";
  static final String PROMPT = LIST + "/prompt";
  static final String TAGS = LIST + "/tags";
  static final String SHARE = LIST + "/teilen";
  static final String SPENDING = LIST + "/verbrauch";
  static final String BRIEFING = LIST + "/mappe";
  static final String TALKS = LIST + "/gespraeche";

  /** Das übergeordnete Gespräch, über die ganze Sammlung statt über einen Artikel. */
  static final String META = LIST + "/reden";

  private ReadLaterRoutes() {}

  static String item(long itemId) {
    return LIST + "/" + itemId;
  }

  /** Das Gespräch über einen Artikel. */
  static String talk(long itemId) {
    return item(itemId) + "/reden";
  }
}
