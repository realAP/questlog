package de.realap.questlog.readlater;

/** Die Sätze über und in der Liste: wie viele, und was, wenn nichts da ist. */
final class ListTexts {

  private ListTexts() {}

  static String count(Place place, ReadingList.View view) {
    int shown = view.items().size();
    String with = place.tag() == null ? "" : " mit „" + place.tag() + "“";
    if (place.query() != null) {
      return shown + " Treffer in allen Einträgen" + with;
    }
    String what = place.archive() ? "archiviert" : "ungelesen";
    if (place.tag() != null) {
      return shown + " von " + view.baseCount() + " " + what + with;
    }
    return place.archive()
        ? view.baseCount() + " archiviert, lange nicht gelesen"
        : view.openCount() + " ungelesen";
  }

  static String empty(Place place) {
    if (place.query() != null) {
      String with = place.tag() == null ? "" : " mit „" + place.tag() + "“";
      return "Kein Titel passt zu „" + place.query() + "“" + with + ".";
    }
    if (place.tag() != null) {
      return place.archive()
          ? "Im Archiv liegt nichts mit „" + place.tag() + "“."
          : "Nichts Ungelesenes mit „" + place.tag() + "“.";
    }
    return place.archive()
        ? "Im Archiv liegt nichts."
        : "Alles gelesen. Neue Links kommen über „Link einfügen“ oder das Teilen-Menü.";
  }
}
