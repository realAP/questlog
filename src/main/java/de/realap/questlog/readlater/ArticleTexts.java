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
// Eine Kette mit vielen kleinen Schritten: holen, putzen, melden, speichern, neu versuchen.
@SuppressWarnings("PMD.TooManyMethods")
@Service
class ArticleTexts {

  /** Gemütliches Lesetempo in Wörtern pro Minute. */
  static final int WORDS_PER_MINUTE = 200;

  /** Längster Rohtext, den wir annehmen; darüber wird abgeschnitten statt abgelehnt. */
  static final int MAX_PASTED = 200_000;

  /** Ab so vielen vergeblichen Durchläufen hintereinander ist es kein Ausrutscher mehr. */
  static final int QUIET_TRIES = 3;

  private static final Logger LOG = LoggerFactory.getLogger(ArticleTexts.class);

  private final ReadLaterItemRepository items;
  private final ArticleSource source;
  private final TextCleaner cleaner;
  private final KiProperties properties;
  private final TransactionTemplate transaction;
  private final Clock clock;

  /** Wie oft der Container hintereinander nicht geantwortet hat. */
  private int unreachable;

  ArticleTexts(
      ReadLaterItemRepository items,
      ArticleSource source,
      TextCleaner cleaner,
      KiProperties properties,
      TransactionTemplate transaction,
      Clock clock) {
    this.items = items;
    this.source = source;
    this.cleaner = cleaner;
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
   * Nimmt Text, den der User selbst eingefügt hat. Geputzt wird er im nächsten Durchlauf.
   *
   * @throws IllegalArgumentException wenn gar kein Text kommt
   */
  void paste(long itemId, String raw) {
    String text = raw == null ? "" : raw.strip();
    if (text.isBlank()) {
      throw new IllegalArgumentException("Kein Text eingefügt");
    }
    String capped = text.length() > MAX_PASTED ? text.substring(0, MAX_PASTED) : text;
    transaction.executeWithoutResult(status ->
        items
            .findById(itemId)
            .orElseThrow(() -> new NotFound("Eintrag " + itemId))
            .pasteText(capped));
    LOG.info(
        "Eintrag {}: Text eingefügt, {} Zeichen, kommt gleich zum Putzen", itemId, capped.length());
  }

  /** Noch einmal versuchen, wenn das Holen an der Technik gescheitert ist. */
  void retry(long itemId) {
    transaction.executeWithoutResult(status ->
        items.findById(itemId).orElseThrow(() -> new NotFound("Eintrag " + itemId)).retryText());
    LOG.info("Eintrag {}: Text wird noch einmal geholt", itemId);
  }

  /**
   * Bearbeitet den nächsten offenen Eintrag.
   *
   * @return ob es lohnt, gleich weiterzumachen
   */
  boolean next() {
    Optional<ReadLaterItem> pasted =
        items.findFirstByPastedTextIsNotNullAndDeletedAtIsNullOrderByItemIdAsc();
    if (pasted.isPresent()) {
      return cleanPasted(pasted.get());
    }
    Instant before = Instant.now(clock).minus(properties.delay());
    Optional<ReadLaterItem> open = items.nextWithoutText(before);
    if (open.isEmpty()) {
      return false;
    }
    ReadLaterItem item = open.get();
    if (item.getKind() == ItemKind.VIDEO || HackerNews.isThread(item.getOpenUrl())) {
      LOG.info("Eintrag {}: kein Text nötig ({})", item.getId(), kindOf(item));
      store(item.getId(), ArticleSource.Article.free(TextStatus.SKIPPED, null, null, null));
      return true;
    }
    LOG.info("Eintrag {}: Text holen von {}", item.getId(), LogText.oneLine(item.getOpenUrl()));
    long start = System.nanoTime();
    try {
      ArticleSource.Article article = source.extract(item.getOpenUrl());
      online();
      report(item, article, start);
      store(item.getId(), article);
      return true;
    } catch (ArticleSource.Unavailable e) {
      return offline();
    }
  }

  /** Putzt eingefügten Rohtext. Er wird nur einmal versucht; danach ist die Spalte leer. */
  private boolean cleanPasted(ReadLaterItem item) {
    String raw = item.getPastedText();
    LOG.info("Eintrag {}: eingefügten Text putzen, {} Zeichen roh", item.getId(), raw.length());
    long start = System.nanoTime();
    ArticleSource.Article article;
    try {
      article = cleaner.clean(raw);
    } catch (ArticleSource.Unavailable e) {
      return offline();
    }
    online();
    report(item, article, start);
    transaction.executeWithoutResult(status ->
        items
            .findById(item.getId())
            .ifPresent(fresh -> {
              fresh.pastedHandled();
              fresh.spentOnKi(article.cost());
              if (article.status() == TextStatus.FAILED) {
                fresh.storeText(TextStatus.FAILED, null, null, article.note(), null);
              } else {
                fresh.storeText(
                    article.status(),
                    article.text(),
                    article.language(),
                    article.note(),
                    minutes(article.text()));
              }
            }));
    return true;
  }

  /**
   * Der Container hat nicht geantwortet. Einmal ist nichts, mehrmals hintereinander heißt: Er läuft
   * nicht, oder Claude ist nicht angemeldet. Dann steht es als Warnung im Log.
   *
   * @return immer {@code false}: Dieser Durchlauf ist zu Ende
   */
  private boolean offline() {
    unreachable++;
    if (unreachable < QUIET_TRIES) {
      LOG.info("KI-Container nicht erreichbar, später noch einmal");
    } else {
      LOG.warn(
          "KI-Container seit {} Durchläufen nicht erreichbar: Läuft er? Ist Claude angemeldet?"
              + " Solange bleibt jeder Eintrag ohne Text.",
          unreachable);
    }
    return false;
  }

  /** Der Container antwortet wieder; nach einer Pause ist das eine Zeile wert. */
  private void online() {
    if (unreachable > 0) {
      LOG.info("KI-Container antwortet wieder, nach {} vergeblichen Durchläufen", unreachable);
      unreachable = 0;
    }
  }

  private static String kindOf(ReadLaterItem item) {
    return item.getKind() == ItemKind.VIDEO ? "Video" : "Hacker-News-Diskussion";
  }

  /** Eine Zeile pro Artikel: was der Container geliefert hat und wie lange er gebraucht hat. */
  private void report(ReadLaterItem item, ArticleSource.Article article, long start) {
    long seconds = (System.nanoTime() - start) / 1_000_000_000L;
    if (article.status() == TextStatus.FAILED) {
      LOG.warn(
          "Eintrag {}: kein Text nach {} s ({})",
          item.getId(),
          seconds,
          LogText.oneLine(article.note() == null ? "ohne Grund" : article.note()));
      return;
    }
    String text = article.text() == null ? "" : article.text();
    LOG.info(
        "Eintrag {}: Text da nach {} s, {} Zeichen, {} Min Lesezeit, Sprache {}{}",
        item.getId(),
        seconds,
        text.length(),
        minutes(text),
        LogText.oneLine(article.language() == null ? "unbekannt" : article.language()),
        article.status() == TextStatus.PARTIAL ? ", nur teilweise" : "");
  }

  private void store(long itemId, ArticleSource.Article article) {
    transaction.executeWithoutResult(status ->
        items
            .findById(itemId)
            .ifPresent(item -> {
              item.spentOnKi(article.cost());
              if (article.status() == TextStatus.FAILED && item.failedText(properties.attempts())) {
                LOG.warn(
                    "Eintrag {}: nach {} Versuchen aufgegeben, es gibt keinen Text",
                    itemId,
                    properties.attempts());
                item.storeText(article.status(), null, null, article.note(), null);
              } else if (article.status() == TextStatus.FAILED) {
                LOG.info(
                    "Eintrag {}: Versuch {} von {}, später noch einmal",
                    itemId,
                    item.getTextAttempts(),
                    properties.attempts());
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
