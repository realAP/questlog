package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Holt nach dem Speichern den Artikeltext (#87) und rechnet daraus die Lesezeit aus (#92). Ein
 * Eintrag nach dem anderen, das Neueste zuerst; der Text wird später auch vorgelesen.
 *
 * <p>Gewartet wird {@code delay} nach dem Speichern, damit Hacker News den Eintrag schon auf den
 * Artikel umgezogen hat. Während Claude arbeitet (bis zu Minuten), ist keine Transaktion offen;
 * gespeichert wird danach in einer kurzen, die den Eintrag frisch lädt.
 */
@Service
class ArticleTexts {

  /** Gemütliches Lesetempo in Wörtern pro Minute. */
  static final int WORDS_PER_MINUTE = 200;

  private static final Logger LOG = LoggerFactory.getLogger(ArticleTexts.class);

  private final ReadLaterItemRepository items;
  private final ArticleSource source;
  private final KiProperties properties;
  private final TransactionTemplate transaction;
  private final Clock clock;

  ArticleTexts(
      ReadLaterItemRepository items,
      ArticleSource source,
      KiProperties properties,
      TransactionTemplate transaction,
      Clock clock) {
    this.items = items;
    this.source = source;
    this.properties = properties;
    this.transaction = transaction;
    this.clock = clock;
  }

  @Scheduled(
      initialDelayString = "${questlog.ki.tick:PT30S}",
      fixedDelayString = "${questlog.ki.tick:PT30S}")
  void tick() {
    // Weiter, bis nichts mehr offen ist oder der Container nicht antwortet.
    boolean more = properties.enabled();
    while (more) {
      more = next();
    }
  }

  /**
   * Bearbeitet den nächsten offenen Eintrag.
   *
   * @return ob es lohnt, gleich weiterzumachen
   */
  boolean next() {
    Instant before = Instant.now(clock).minus(properties.delay());
    Optional<ReadLaterItem> open = items.nextWithoutText(before);
    if (open.isEmpty()) {
      return false;
    }
    ReadLaterItem item = open.get();
    if (item.getKind() == ItemKind.VIDEO || HackerNews.isThread(item.getOpenUrl())) {
      store(item.getId(), new ArticleSource.Article(TextStatus.SKIPPED, null, null, null));
      return true;
    }
    try {
      store(item.getId(), source.extract(item.getOpenUrl()));
      return true;
    } catch (ArticleSource.Unavailable e) {
      LOG.info("KI-Container nicht erreichbar, später noch einmal");
      return false;
    }
  }

  private void store(long itemId, ArticleSource.Article article) {
    transaction.executeWithoutResult(status ->
        items
            .findById(itemId)
            .ifPresent(item -> {
              if (article.status() == TextStatus.FAILED && item.failedText(properties.attempts())) {
                item.storeText(article.status(), null, null, article.note(), null);
              } else if (article.status() != TextStatus.FAILED) {
                item.storeText(
                    article.status(),
                    article.text(),
                    article.language(),
                    article.note(),
                    minutes(article.text()));
              }
            }));
  }

  /** Lesezeit in ganzen Minuten, mindestens eine; ohne Text keine. */
  static Integer minutes(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    int words = text.strip().split("\\s+").length;
    return Math.max(1, Math.round((float) words / WORDS_PER_MINUTE));
  }
}
