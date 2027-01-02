package de.realap.questlog.speech;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.OptionalInt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vorlesen von außen: Text abgeben, Stand abfragen, fertige Datei holen. Die Arbeit selbst macht
 * {@link SpeechWorker} im Hintergrund.
 */
@Service
public class Speech {

  private static final Logger LOG = LoggerFactory.getLogger(Speech.class);

  private final SpeechJobRepository jobs;
  private final SpeechProperties properties;
  private final Clock clock;

  Speech(SpeechJobRepository jobs, SpeechProperties properties, Clock clock) {
    this.jobs = jobs;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Stand eines Auftrags.
   *
   * @param jobId Nummer des Auftrags
   * @param status wo er steht
   * @param billedCharacters abgerechnete Zeichen, sobald fertig
   * @param error was zuletzt schiefging, sonst leer
   * @param seconds Spieldauer, sobald die Datei da ist
   */
  public record Job(
      long jobId, JobStatus status, Integer billedCharacters, String error, Integer seconds) {}

  /** Ob ein API-Schlüssel gesetzt ist. Ohne bleiben Aufträge in der Warteschlange. */
  public boolean enabled() {
    return properties.enabled();
  }

  /**
   * Was der Anbieter für so viele Zeichen berechnet. Abgerechnet wird je Eingabezeichen, der Preis
   * steht in den Einstellungen.
   *
   * @return Preis in Cent, aufgerundet auf Zehntel
   */
  public BigDecimal price(long characters) {
    return properties
        .pricePer10k()
        .multiply(BigDecimal.valueOf(characters))
        .divide(BigDecimal.valueOf(10_000), 4, RoundingMode.HALF_UP)
        .multiply(BigDecimal.valueOf(100))
        .setScale(1, RoundingMode.HALF_UP);
  }

  /**
   * Derselbe Preis zum Anzeigen, etwa {@code 3,4 ct}. Ein gratis Modell sagt das auch so, damit vor
   * dem Antippen klar ist, dass nichts berechnet wird.
   */
  public String priceText(long characters) {
    return properties.free()
        ? "gratis"
        : price(characters).toPlainString().replace('.', ',') + "\u00a0ct";
  }

  /** Was bisher insgesamt vorgelesen wurde, in berechneten Zeichen. */
  @Transactional(readOnly = true)
  public long billedCharacters() {
    return jobs.billedCharacters();
  }

  /**
   * Gibt Text zum Vorlesen ab. Derselbe Text in derselben Sprache ergibt denselben Auftrag und wird
   * nicht noch einmal bezahlt. Ein fehlgeschlagener Auftrag wird dabei neu angestoßen.
   *
   * @return die Nummer des Auftrags
   */
  @Transactional
  public long request(String text, Language language) {
    if (text == null || text.isBlank()) {
      throw new IllegalArgumentException("Kein Text zum Vorlesen");
    }
    Instant now = Instant.now(clock);
    String fingerprint = fingerprint(text, language);
    Optional<SpeechJob> known = jobs.findByFingerprint(fingerprint);
    SpeechJob job =
        known.orElseGet(() -> jobs.save(new SpeechJob(fingerprint, language, text, now)));
    if (known.isPresent()) {
      // Derselbe Text wurde schon einmal gesprochen: MOSS bekommt ihn nicht noch einmal.
      LOG.info(
          "Vorlese-Auftrag {} wiederverwendet, {} Zeichen {} kosten nichts",
          job.getId(),
          text.length(),
          language);
    } else {
      LOG.info("Vorlese-Auftrag {} angelegt: {} Zeichen {}", job.getId(), text.length(), language);
    }
    if (job.getStatus() == JobStatus.FAILED) {
      LOG.info("Vorlese-Auftrag {} war fehlgeschlagen, kommt noch einmal dran", job.getId());
      job.requeue(now);
    }
    return job.getId();
  }

  /** Stand eines Auftrags. */
  @Transactional(readOnly = true)
  public Optional<Job> job(long jobId) {
    return jobs.findById(jobId)
        .map(job ->
            new Job(
                job.getId(),
                job.getStatus(),
                job.getBilledCharacters(),
                job.getError(),
                seconds(job)));
  }

  private Integer seconds(SpeechJob job) {
    if (job.getStatus() != JobStatus.READY || job.getAudioFile() == null) {
      return null;
    }
    Path file = properties.audioDir().resolve(job.getAudioFile());
    try {
      OptionalInt seconds = AudioFile.seconds(file);
      return seconds.isPresent() ? seconds.getAsInt() : null;
    } catch (IOException e) {
      return null;
    }
  }

  /** Die fertige Audiodatei, sobald es sie gibt. */
  @Transactional(readOnly = true)
  public Optional<Path> audio(long jobId) {
    return jobs.findById(jobId)
        .filter(job -> job.getStatus() == JobStatus.READY && job.getAudioFile() != null)
        .map(job -> properties.audioDir().resolve(job.getAudioFile()))
        .filter(Files::isRegularFile);
  }

  private String fingerprint(String text, Language language) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      String settings =
          properties.model() + "|" + properties.voiceId() + "|" + language.name() + "\n";
      digest.update(settings.getBytes(StandardCharsets.UTF_8));
      digest.update(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest.digest());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 fehlt", e);
    }
  }
}
