package de.realap.questlog.readlater;

import org.springframework.web.util.UriComponentsBuilder;

/**
 * Wo man in der Liste steht: Suche, Tag-Filter und Ablage. Steht in der Adresse, damit es beim
 * Zurückkommen aus dem Detail erhalten bleibt.
 *
 * @param query Suchbegriff, sonst {@code null}
 * @param tag Tag-Filter, sonst {@code null}
 * @param archive ob das Archiv gezeigt wird
 */
record Place(String query, String tag, boolean archive) {

  static final String IN_ARCHIVE = "archiv";

  static Place from(String query, String tag, String shelf) {
    return new Place(blankToNull(query), blankToNull(tag), IN_ARCHIVE.equals(shelf));
  }

  Shelf shelf() {
    return archive ? Shelf.ARCHIVE : Shelf.OPEN;
  }

  Place withTag(String newTag) {
    return new Place(query, blankToNull(newTag), archive);
  }

  String listUrl() {
    return url(archive ? ReadLaterRoutes.ARCHIVE : ReadLaterRoutes.LIST, false);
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
    if (withShelf && archive) {
      builder.queryParam("in", IN_ARCHIVE);
    }
    return builder.encode().toUriString();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.strip();
  }
}
