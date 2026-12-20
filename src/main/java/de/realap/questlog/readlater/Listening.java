package de.realap.questlog.readlater;

import de.realap.questlog.speech.Language;
import de.realap.questlog.speech.Speech;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vorlesen eines Eintrags (#88, #89): Audio aus dem Artikeltext anstoßen, den Stand für die Kachel
 * lesen, die Datei holen und merken, wo man beim Hören war.
 */
@Service
class Listening {

  private final ReadLaterItemRepository items;
  private final Speech speech;

  Listening(ReadLaterItemRepository items, Speech speech) {
    this.items = items;
    this.speech = speech;
  }

  /** Stößt das Audio an, falls es Text gibt; gleicher Text kostet nur einmal. */
  @Transactional
  Voice start(long itemId) {
    ReadLaterItem item = find(itemId);
    Optional<Language> language = Language.fromCode(item.getLanguage());
    if (hasText(item) && language.isPresent()) {
      item.startSpeech(speech.request(item.getArticleText(), language.get()));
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
      return state(Voice.State.NONE, item);
    }
    if (text == null) {
      return state(Voice.State.WAITING, item);
    }
    if (!hasText(item)) {
      return state(Voice.State.NO_TEXT, item);
    }
    if (Language.fromCode(item.getLanguage()).isEmpty()) {
      return state(Voice.State.OTHER_LANGUAGE, item);
    }
    return Optional.ofNullable(item.getSpeechJobId())
        .flatMap(speech::job)
        .map(job -> fromJob(job, item))
        .orElseGet(() -> state(Voice.State.NEW, item));
  }

  private Voice fromJob(Speech.Job job, ReadLaterItem item) {
    return switch (job.status()) {
      case READY -> Voice.from(Voice.State.READY, job.seconds(), item.getListenSeconds());
      case FAILED -> state(Voice.State.FAILED, item);
      case UNCLEAR -> state(Voice.State.STUCK, item);
      case QUEUED, SENDING, SUBMITTED ->
          state(speech.enabled() ? Voice.State.PREPARING : Voice.State.NO_KEY, item);
    };
  }

  /** Die fertige Audiodatei. */
  @Transactional(readOnly = true)
  Optional<Path> audio(long itemId) {
    return Optional.ofNullable(find(itemId).getSpeechJobId()).flatMap(speech::audio);
  }

  /** Merkt sich, wo man beim Hören war. */
  @Transactional
  void position(long itemId, int seconds) {
    find(itemId).listenedTo(seconds);
  }

  private static Voice state(Voice.State state, ReadLaterItem item) {
    return Voice.from(state, null, item.getListenSeconds());
  }

  private static boolean hasText(ReadLaterItem item) {
    return (item.getTextStatus() == TextStatus.COMPLETE
            || item.getTextStatus() == TextStatus.PARTIAL)
        && item.getArticleText() != null
        && !item.getArticleText().isBlank();
  }

  private ReadLaterItem find(long itemId) {
    return items.findById(itemId).orElseThrow(() -> new NotFound("Eintrag " + itemId));
  }
}
