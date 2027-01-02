package de.realap.questlog.readlater;

import de.realap.questlog.speech.JobStatus;
import de.realap.questlog.speech.Language;
import de.realap.questlog.speech.Speech;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vorlesen eines Eintrags (#88, #89, #91): Fassung wählen (Original oder Deutsch), Audio anstoßen,
 * den Stand für die Kachel lesen, die Datei holen und merken, wo man beim Hören war.
 */
// Vorlesen hat viele kleine Zustände; jede Frage bekommt ihre eigene Methode.
@SuppressWarnings("PMD.TooManyMethods")
@Service
class Listening {

  private static final Logger LOG = LoggerFactory.getLogger(Listening.class);

  private final ReadLaterItemRepository items;
  private final ListeningVersionRepository versions;
  private final Speech speech;
  private final Clock clock;

  Listening(
      ReadLaterItemRepository items,
      ListeningVersionRepository versions,
      Speech speech,
      Clock clock) {
    this.items = items;
    this.versions = versions;
    this.speech = speech;
    this.clock = clock;
  }

  /**
   * Wählt eine Fassung und stößt sie an, falls es sie noch nicht gibt oder sie gescheitert ist.
   * Ohne Angabe gilt das Original, aber nur bei deutschen Artikeln; sonst wird erst gefragt.
   */
  @Transactional
  Voice select(long itemId, VersionKind wanted) {
    ReadLaterItem item = find(itemId);
    Optional<VersionKind> kind = Optional.ofNullable(wanted).or(() -> VersionRules.standard(item));
    if (VersionRules.hasText(item) && kind.isPresent() && VersionRules.allowed(item, kind.get())) {
      Instant now = Instant.now(clock);
      versions
          .findByItemIdAndKind(itemId, kind.get())
          .ifPresentOrElse(
              version -> {
                LOG.info("Eintrag {}: Fassung {} gewählt", itemId, kind.get());
                version.choose(now);
                retry(item, version);
              },
              () -> {
                LOG.info("Eintrag {}: Fassung {} wird neu angelegt", itemId, kind.get());
                versions.save(create(item, kind.get(), now));
              });
    }
    return voice(item);
  }

  @Transactional(readOnly = true)
  Voice voice(long itemId) {
    return voice(find(itemId));
  }

  Voice voice(ReadLaterItem item) {
    TextStatus text = item.getTextStatus();
    if (item.getKind() == ItemKind.VIDEO || text == TextStatus.SKIPPED) {
      return Voice.from(Voice.State.NONE, null, 0);
    }
    if (text == null) {
      return Voice.from(Voice.State.WAITING, null, 0);
    }
    if (!VersionRules.hasText(item)) {
      return Voice.from(Voice.State.NO_TEXT, null, 0);
    }
    List<ListeningVersion> all = versions.findByItemIdOrderByChosenAtDesc(item.getId());
    Voice.Versions choice = VersionRules.choice(item, all);
    if (all.isEmpty()) {
      return Voice.from(Voice.State.NEW, null, 0, null, price(item), choice);
    }
    return state(all.getFirst(), choice);
  }

  /**
   * Was das Vorlesen dieses Artikels kosten wird. Abgerechnet wird je Eingabezeichen; steht es vor
   * dem Antippen in der Kachel, weiß man vorher, worauf man sich einlässt.
   */
  private String price(ReadLaterItem item) {
    String text = item.getArticleText();
    if (text == null || text.isBlank()) {
      return "";
    }
    return speech.priceText(text.length());
  }

  /** Die fertige Audiodatei einer Fassung. */
  @Transactional(readOnly = true)
  Optional<Path> audio(long itemId, VersionKind kind) {
    return versions
        .findByItemIdAndKind(itemId, kind)
        .map(ListeningVersion::getSpeechJobId)
        .flatMap(speech::audio);
  }

  /** Merkt sich, wo man in dieser Fassung beim Hören war. */
  @Transactional
  void position(long itemId, VersionKind kind, int seconds) {
    versions.findByItemIdAndKind(itemId, kind).ifPresent(version -> version.listenedTo(seconds));
  }

  private Voice state(ListeningVersion version, Voice.Versions choice) {
    int position = version.getListenSeconds();
    if (version.getStatus() == VersionStatus.FAILED) {
      return Voice.from(Voice.State.FAILED, null, position, null, "", choice);
    }
    if (version.getStatus() == VersionStatus.TRANSLATING) {
      String step =
          version.getSectionsTotal() > 1
              ? "Übersetzen %d von %d"
                  .formatted(version.getSectionsDone() + 1, version.getSectionsTotal())
              : null;
      return Voice.from(Voice.State.TRANSLATING, null, position, step, "", choice);
    }
    return Optional.ofNullable(version.getSpeechJobId())
        .flatMap(speech::job)
        .map(job -> audioState(job, position, choice))
        .orElseGet(() -> Voice.from(Voice.State.FAILED, null, position, null, "", choice));
  }

  private Voice audioState(Speech.Job job, int position, Voice.Versions choice) {
    Voice.State state =
        switch (job.status()) {
          case READY -> Voice.State.READY;
          case FAILED -> Voice.State.FAILED;
          case UNCLEAR -> Voice.State.STUCK;
          case QUEUED, SENDING, SUBMITTED ->
              speech.enabled() ? Voice.State.PREPARING : Voice.State.NO_KEY;
        };
    return Voice.from(state, job.seconds(), position, null, "", choice);
  }

  private ListeningVersion create(ReadLaterItem item, VersionKind kind, Instant now) {
    if (kind == VersionKind.ORIGINAL) {
      Language language = Language.fromCode(item.getLanguage()).orElseThrow();
      return ListeningVersion.original(
          item.getId(), speech.request(item.getArticleText(), language), now);
    }
    return ListeningVersion.german(item.getId(), Sections.split(item.getArticleText()).size(), now);
  }

  /** Gescheiterte Übersetzung macht weiter, gescheitertes Audio wird neu angefordert. */
  private void retry(ReadLaterItem item, ListeningVersion version) {
    if (version.getStatus() == VersionStatus.FAILED) {
      version.retryTranslation();
      return;
    }
    if (version.getStatus() != VersionStatus.READY) {
      return;
    }
    boolean failed =
        Optional.ofNullable(version.getSpeechJobId())
            .flatMap(speech::job)
            .map(job -> job.status() == JobStatus.FAILED)
            .orElse(true);
    if (failed) {
      String text =
          version.getKind() == VersionKind.ORIGINAL ? item.getArticleText() : version.getText();
      Language language =
          version.getKind() == VersionKind.ORIGINAL
              ? Language.fromCode(item.getLanguage()).orElseThrow()
              : Language.GERMAN;
      version.speaking(speech.request(text, language));
    }
  }

  private ReadLaterItem find(long itemId) {
    return items.findById(itemId).orElseThrow(() -> new NotFound("Eintrag " + itemId));
  }
}
