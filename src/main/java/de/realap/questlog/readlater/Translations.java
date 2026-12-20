package de.realap.questlog.readlater;

import de.realap.questlog.speech.Language;
import de.realap.questlog.speech.Speech;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Übersetzt gewählte deutsche Fassungen (#91), ein Abschnitt nach dem anderen, und stößt danach das
 * Audio an. Während der Übersetzer arbeitet, ist keine Transaktion offen; jeder fertige Abschnitt
 * wird sofort gespeichert, damit ein Neustart dort weitermacht.
 */
@Service
class Translations {

  private static final Logger LOG = LoggerFactory.getLogger(Translations.class);

  private final ListeningVersionRepository versions;
  private final ReadLaterItemRepository items;
  private final Translator translator;
  private final Speech speech;
  private final KiProperties properties;
  private final TransactionTemplate transaction;

  Translations(
      ListeningVersionRepository versions,
      ReadLaterItemRepository items,
      Translator translator,
      Speech speech,
      KiProperties properties,
      TransactionTemplate transaction) {
    this.versions = versions;
    this.items = items;
    this.translator = translator;
    this.speech = speech;
    this.properties = properties;
    this.transaction = transaction;
  }

  @Scheduled(
      initialDelayString = "${questlog.ki.translate-tick:PT5S}",
      fixedDelayString = "${questlog.ki.translate-tick:PT5S}")
  void tick() {
    boolean more = properties.enabled();
    while (more) {
      more = next();
    }
  }

  /**
   * Übersetzt den nächsten Abschnitt.
   *
   * @return ob es lohnt, gleich weiterzumachen
   */
  boolean next() {
    Optional<ListeningVersion> open =
        versions.findFirstByStatusOrderByVersionIdAsc(VersionStatus.TRANSLATING);
    if (open.isEmpty()) {
      return false;
    }
    ListeningVersion version = open.get();
    Optional<String> original =
        items.findById(version.getItemId()).map(ReadLaterItem::getArticleText);
    List<String> sections = original.map(Sections::split).orElse(List.of());
    if (version.getSectionsDone() >= sections.size()) {
      save(version.getId(), null, 0);
      return true;
    }
    int done = version.getSectionsDone();
    String section = sections.get(done);
    if (done == 0) {
      LOG.info(
          "Eintrag {}: übersetzen nach Deutsch, {} Abschnitte",
          version.getItemId(),
          sections.size());
    }
    long start = System.nanoTime();
    try {
      Translator.Translated translated = translator.translate(section);
      save(version.getId(), translated.text(), translated.cost());
      LOG.info(
          "Eintrag {}: Abschnitt {} von {} übersetzt, {} Zeichen in {} s",
          version.getItemId(),
          done + 1,
          sections.size(),
          section.length(),
          (System.nanoTime() - start) / 1_000_000_000L);
    } catch (ArticleSource.Unavailable e) {
      LOG.info("KI-Container nicht erreichbar, Übersetzen später");
      return false;
    } catch (Translator.Failed e) {
      LOG.warn(
          "Eintrag {}: Abschnitt {} von {} ließ sich nicht übersetzen",
          version.getItemId(),
          done + 1,
          sections.size());
      transaction.executeWithoutResult(status ->
          versions
              .findById(version.getId())
              .ifPresent(fresh -> fresh.failedSection(properties.attempts())));
    }
    return true;
  }

  /** Speichert den Abschnitt; ist es der letzte, geht der Text ans Vorlesen. */
  private void save(long versionId, String section, double cost) {
    transaction.executeWithoutResult(status ->
        versions
            .findById(versionId)
            .ifPresent(version -> {
              if (section != null) {
                version.translated(section);
              }
              items.findById(version.getItemId()).ifPresent(item -> item.spentOnKi(cost));
              if (version.fullyTranslated()) {
                long jobId = speech.request(version.getText(), Language.GERMAN);
                version.speaking(jobId);
                LOG.info(
                    "Eintrag {}: Übersetzung fertig, {} Zeichen, Vorlese-Auftrag {}",
                    version.getItemId(),
                    version.getText().length(),
                    jobId);
              }
            }));
  }
}
