package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Der Prompt fürs Zusammenfassen, so wie der User ihn haben will. Ohne eigene Fassung gilt der aus
 * dem Container; die eigene wird bei jedem Durchlauf mitgeschickt.
 *
 * <p>Der Platzhalter {@code {{TEXT}}} muss drinbleiben, sonst bekommt die KI den Artikel nie zu
 * sehen und schreibt sich etwas aus.
 */
@Service
class Prompts {

  /** Der Name der einzigen Fassung, die es heute gibt. */
  static final String SUMMARIZE = "summarize";

  static final String PLACEHOLDER = "{{TEXT}}";

  /** Länger nimmt der Container nicht an. */
  static final int MAX = 8_000;

  private static final Logger LOG = LoggerFactory.getLogger(Prompts.class);

  private final KiPromptRepository stored;
  private final Summarizer summarizer;
  private final Clock clock;

  Prompts(KiPromptRepository stored, Summarizer summarizer, Clock clock) {
    this.stored = stored;
    this.summarizer = summarizer;
    this.clock = clock;
  }

  /**
   * Was auf der Seite steht.
   *
   * @param text der Prompt, eigener oder Standard
   * @param own ob es die eigene Fassung ist
   * @param changed wann sie zuletzt geändert wurde, sonst {@code null}
   * @param reachable ob der Container antwortet; sonst gibt es keinen Standard zu zeigen
   */
  record View(String text, boolean own, Instant changed, boolean reachable) {}

  /** Die eigene Fassung, falls es eine gibt. Geht an den Container. */
  @Transactional(readOnly = true)
  Optional<String> own() {
    return stored.findById(SUMMARIZE).map(KiPrompt::getText);
  }

  /** Eigene Fassung, sonst der Standard aus dem Container. */
  @Transactional(readOnly = true)
  View show() {
    Optional<KiPrompt> mine = stored.findById(SUMMARIZE);
    if (mine.isPresent()) {
      return new View(mine.get().getText(), true, mine.get().getChangedAt(), true);
    }
    try {
      return new View(summarizer.defaultPrompt(), false, null, true);
    } catch (ArticleSource.Unavailable e) {
      LOG.info("KI-Container nicht erreichbar, Standard-Prompt nicht zu holen");
      return new View("", false, null, false);
    }
  }

  /**
   * Eigene Fassung merken.
   *
   * @throws IllegalArgumentException wenn der Platzhalter fehlt oder der Text zu lang ist
   */
  @Transactional
  void save(String text) {
    String clean = text == null ? "" : text.strip();
    if (clean.isEmpty() || clean.length() > MAX) {
      throw new IllegalArgumentException("Prompt mit 1 bis " + MAX + " Zeichen erwartet");
    }
    if (!clean.contains(PLACEHOLDER)) {
      throw new IllegalArgumentException(PLACEHOLDER + " muss drinstehen");
    }
    Instant now = Instant.now(clock);
    stored
        .findById(SUMMARIZE)
        .ifPresentOrElse(
            mine -> mine.change(clean, now),
            () -> stored.save(new KiPrompt(SUMMARIZE, clean, now)));
    LOG.info("Prompt „{}“ geändert, {} Zeichen", SUMMARIZE, clean.length());
  }

  /** Zurück zum Prompt aus dem Container. */
  @Transactional
  void reset() {
    stored.deleteById(SUMMARIZE);
    LOG.info("Prompt „{}“ auf Standard zurückgesetzt", SUMMARIZE);
  }
}
