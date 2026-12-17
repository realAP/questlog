package de.realap.questlog.readlater;

import java.util.Optional;

/** Hilfen für Adressen, die von außen kommen und kaputt sein dürfen. */
final class LinkAddresses {

  private LinkAddresses() {}

  /** Die Adresse, oder nichts, wenn daraus keine Web-Adresse wird. */
  static Optional<LinkAddress> tryParse(String url) {
    if (url == null || url.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(LinkAddress.parse(url));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
