package de.realap.questlog.readlater;

import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Schreibt zu jedem Artikel eine Kurzfassung, sobald sein Text da ist. Ein Eintrag nach dem
 * anderen, das Neueste zuerst.
 *
 * <p>Während die KI arbeitet, ist keine Transaktion offen; gespeichert wird danach in einer kurzen,
 * die den Eintrag frisch lädt.
 */
@Service
class Summaries {

  /** Mehr Text braucht die Kurzfassung nicht; der Anfang eines Artikels sagt, worum es geht. */
  static final int ENOUGH = 20_000;

  private static final Logger LOG = LoggerFactory.getLogger(Summaries.class);

  private final ReadLaterItemRepository items;
  private final java.time.Clock clock;
  private final Summarizer summarizer;
  private final Prompts prompts;
  private final KiProperties properties;
  private final TransactionTemplate transaction;

  Summaries(
      ReadLaterItemRepository items,
      Summarizer summarizer,
      Prompts prompts,
      KiProperties properties,
      TransactionTemplate transaction,
      java.time.Clock clock) {
    this.items = items;
    this.clock = clock;
    this.summarizer = summarizer;
    this.prompts = prompts;
    this.properties = properties;
    this.transaction = transaction;
  }

  @Scheduled(fixedDelayString = "${questlog.ki.tick:PT30S}", initialDelayString = "PT40S")
  void tick() {
    if (!properties.enabled()) {
      return;
    }
    boolean more = true;
    while (more) {
      more = next();
    }
  }

  /**
   * Rückmeldung zur Kurzfassung: Daumen und ein Satz dazu. Derselbe Daumen noch einmal nimmt die
   * Bewertung zurück.
   */
  void rate(long itemId, String vote, String comment) {
    transaction.executeWithoutResult(status ->
        items
            .findById(itemId)
            .orElseThrow(() -> new NotFound("Eintrag " + itemId))
            .rateSummary(vote, comment, java.time.Instant.now(clock)));
    LOG.info("Eintrag {}: Kurzfassung bewertet ({})", itemId, vote == null ? "Anmerkung" : vote);
  }

  /**
   * Fasst den nächsten Artikel zusammen.
   *
   * @return ob es lohnt, gleich weiterzumachen
   */
  boolean next() {
    Optional<ReadLaterItem> open = items.nextWithoutSummary(properties.attempts());
    if (open.isEmpty()) {
      return false;
    }
    ReadLaterItem item = open.get();
    String text = item.getArticleText();
    if (text == null || text.isBlank()) {
      return false;
    }
    String enough = text.length() > ENOUGH ? text.substring(0, ENOUGH) : text;
    LOG.info("Eintrag {}: zusammenfassen, {} Zeichen", item.getId(), enough.length());
    try {
      Summarizer.Summary summary = summarizer.summarize(enough, prompts.own().orElse(null));
      save(item.getId(), summary);
      LOG.info("Eintrag {}: Kurzfassung da, {} Zeichen", item.getId(), summary.text().length());
      return true;
    } catch (ArticleSource.Unavailable e) {
      LOG.info("KI-Container nicht erreichbar, Zusammenfassen später");
      return false;
    } catch (Summarizer.Failed e) {
      LOG.warn("Eintrag {}: Zusammenfassen fehlgeschlagen", item.getId());
      transaction.executeWithoutResult(
          status -> items.findById(item.getId()).ifPresent(ReadLaterItem::failedSummary));
      return true;
    }
  }

  private void save(long itemId, Summarizer.Summary summary) {
    transaction.executeWithoutResult(status ->
        items
            .findById(itemId)
            .ifPresent(fresh -> {
              fresh.summarized(summary.text(), summary.version());
              fresh.spentOnKi(summary.cost());
            }));
  }
}
