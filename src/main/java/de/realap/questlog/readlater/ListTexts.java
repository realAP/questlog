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
    if (place.tag() != null) {
      return shown + " von " + view.baseCount() + " " + what(place.shelf()) + with;
    }
    return view.baseCount() + " " + summary(place.shelf());
  }

  static String empty(Place place) {
    if (place.query() != null) {
      String with = place.tag() == null ? "" : " mit „" + place.tag() + "“";
      return "Kein Titel passt zu „" + place.query() + "“" + with + ".";
    }
    if (place.tag() != null) {
      return nothing(place.shelf()) + " mit „" + place.tag() + "“.";
    }
    return switch (place.shelf()) {
      case OPEN -> "Alles gelesen. Neue Links kommen über „Link einfügen“ oder das Teilen-Menü.";
      case ARCHIVE -> "Im Archiv liegt nichts.";
      case READ -> "Noch nichts abgehakt.";
    };
  }

  /** Das Wort für die Ablage, wenn ein Tag-Filter davor steht. */
  private static String what(Shelf shelf) {
    return switch (shelf) {
      case OPEN -> "ungelesen";
      case ARCHIVE -> "archiviert";
      case READ -> "gelesen";
    };
  }

  /** Die Zeile über der ungefilterten Liste, hinter der Anzahl. */
  private static String summary(Shelf shelf) {
    return switch (shelf) {
      case OPEN -> "ungelesen";
      case ARCHIVE -> "archiviert, lange nicht gelesen";
      case READ -> "gelesen";
    };
  }

  private static String nothing(Shelf shelf) {
    return switch (shelf) {
      case OPEN -> "Nichts Ungelesenes";
      case ARCHIVE -> "Nichts Archiviertes";
      case READ -> "Nichts Gelesenes";
    };
  }
}
