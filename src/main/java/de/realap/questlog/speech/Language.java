package de.realap.questlog.speech;

import java.util.Locale;
import java.util.Optional;

/** Sprache, in der vorgelesen wird. */
public enum Language {
  GERMAN("German"),
  ENGLISH("English");

  private final String apiName;

  Language(String apiName) {
    this.apiName = apiName;
  }

  /**
   * Die Sprache zu einem Code wie {@code de} oder {@code en-US}; leer, wenn sie nicht vorgelesen
   * werden kann.
   */
  public static Optional<Language> fromCode(String code) {
    if (code == null) {
      return Optional.empty();
    }
    String lower = code.strip().toLowerCase(Locale.ROOT);
    if (lower.startsWith("de")) {
      return Optional.of(GERMAN);
    }
    if (lower.startsWith("en")) {
      return Optional.of(ENGLISH);
    }
    return Optional.empty();
  }

  /** So nennt MOSS die Sprache. */
  String mossName() {
    return apiName;
  }
}
