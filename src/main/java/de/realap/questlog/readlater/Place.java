package de.realap.questlog.readlater;

import org.springframework.web.util.UriComponentsBuilder;

/**
 * Wo man in der Liste steht: Suche, Tag-Filter und Ablage. Steht in der Adresse, damit es beim
 * Zurückkommen aus dem Detail erhalten bleibt.
 *
 * @param query Suchbegriff, sonst {@code null}
 * @param tag Tag-Filter, sonst {@code null}
 * @param shelf welche Ablage gezeigt wird
 */
record Place(String query, String tag, Shelf shelf) {

  static final String IN_ARCHIVE = "archiv";
  static final String IN_READ = "gelesen";

  static Place from(String query, String tag, String shelf) {
    Shelf where =
        switch (shelf == null ? "" : shelf) {
          case IN_ARCHIVE -> Shelf.ARCHIVE;
          case IN_READ -> Shelf.READ;
          default -> Shelf.OPEN;
        };
    return new Place(blankToNull(query), blankToNull(tag), where);
  }

  /** Die offene Liste: Nur dort darf man einfügen, und nur dort steht das Menü. */
  boolean open() {
    return shelf == Shelf.OPEN;
  }

  /** Die Überschrift der Ablage, auch für den Zurück-Link aus dem Detail. */
  String title() {
    return switch (shelf) {
      case OPEN -> "Read Later";
      case ARCHIVE -> "Archiv";
      case READ -> "Gelesen";
    };
  }

  /**
   * Die Adresse der Ablage, ohne Suche und Filter: für Formulare, die beides selbst mitschicken.
   */
  String path() {
    return switch (shelf) {
      case OPEN -> ReadLaterRoutes.LIST;
      case ARCHIVE -> ReadLaterRoutes.ARCHIVE;
      case READ -> ReadLaterRoutes.READ;
    };
  }

  /** Der Wert für den Parameter {@code in}, mit dem Formulare die Ablage mitnehmen. */
  String shelfParam() {
    return switch (shelf) {
      case OPEN -> null;
      case ARCHIVE -> IN_ARCHIVE;
      case READ -> IN_READ;
    };
  }

  Place withTag(String newTag) {
    return new Place(query, blankToNull(newTag), shelf);
  }

  String listUrl() {
    return url(path(), false);
  }

  String itemUrl(long itemId) {
    return url(ReadLaterRoutes.item(itemId), true);
  }

  String tagsUrl() {
    var builder = UriComponentsBuilder.fromPath(ReadLaterRoutes.TAGS);
    if (tag != null) {
      builder.queryParam("tag", tag);
    }
    return builder.encode().toUriString();
  }

  private String url(String path, boolean withShelf) {
    var builder = UriComponentsBuilder.fromPath(path);
    if (query != null) {
      builder.queryParam("q", query);
    }
    if (tag != null) {
      builder.queryParam("tag", tag);
    }
    if (withShelf && shelfParam() != null) {
      builder.queryParam("in", shelfParam());
    }
    return builder.encode().toUriString();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}
