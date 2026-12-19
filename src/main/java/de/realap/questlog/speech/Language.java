package de.realap.questlog.speech;

/** Sprache, in der vorgelesen wird. */
public enum Language {
  GERMAN("German"),
  ENGLISH("English");

  private final String apiName;

  Language(String apiName) {
    this.apiName = apiName;
  }

  /** So nennt MOSS die Sprache. */
  String mossName() {
    return apiName;
  }
}
