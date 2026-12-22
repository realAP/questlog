package de.realap.questlog.readlater;

import de.realap.questlog.speech.Language;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Welche Fassungen ein Artikel haben kann (#91): Deutsche Artikel werden im Original vorgelesen.
 * Englische wahlweise im Original oder übersetzt, alle anderen nur übersetzt.
 */
final class VersionRules {

  private VersionRules() {}

  /** Welche Fassungen es für diesen Artikel geben kann und welche gerade gilt. */
  static Voice.Versions choice(ReadLaterItem item, List<ListeningVersion> all) {
    boolean german = isGerman(item);
    boolean original = Language.fromCode(item.getLanguage()).isPresent();
    String current = all.isEmpty() ? "" : all.getFirst().getKind().name();
    List<Voice.Option> options = new ArrayList<>();
    if (!german && original) {
      options.add(option(VersionKind.GERMAN, "DE", all, current));
      options.add(option(VersionKind.ORIGINAL, code(item), all, current));
    }
    return new Voice.Versions(current, !german, original, languageName(item), options);
  }

  private static Voice.Option option(
      VersionKind kind, String label, List<ListeningVersion> all, String current) {
    boolean exists = all.stream().anyMatch(version -> version.getKind() == kind);
    return new Voice.Option(kind.name(), label, exists, kind.name().equals(current));
  }

  static Optional<VersionKind> standard(ReadLaterItem item) {
    return isGerman(item) ? Optional.of(VersionKind.ORIGINAL) : Optional.empty();
  }

  static boolean allowed(ReadLaterItem item, VersionKind kind) {
    return kind == VersionKind.GERMAN
        ? !isGerman(item)
        : Language.fromCode(item.getLanguage()).isPresent();
  }

  private static boolean isGerman(ReadLaterItem item) {
    return Language.fromCode(item.getLanguage())
        .filter(lang -> lang == Language.GERMAN)
        .isPresent();
  }

  private static String code(ReadLaterItem item) {
    String language = item.getLanguage();
    return language == null || language.length() < 2
        ? "OR"
        : language.substring(0, 2).toUpperCase(Locale.ROOT);
  }

  private static String languageName(ReadLaterItem item) {
    return Language.fromCode(item.getLanguage())
        .map(lang -> lang == Language.GERMAN ? "Deutsch" : "Englisch")
        .orElse("");
  }

  /** Ob es Artikeltext zum Vorlesen gibt. */
  static boolean hasText(ReadLaterItem item) {
    return (item.getTextStatus() == TextStatus.COMPLETE
            || item.getTextStatus() == TextStatus.PARTIAL)
        && item.getArticleText() != null
        && !item.getArticleText().isBlank();
  }
}
