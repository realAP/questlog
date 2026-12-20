package de.realap.questlog.speech;

import java.io.IOException;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vorlesen von außen: Text abgeben, Stand abfragen, fertige Datei holen. Die Arbeit selbst macht
 * {@link SpeechWorker} im Hintergrund.
 */
@Service
public class Speech {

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
    SpeechJob job =
        jobs.findByFingerprint(fingerprint)
            .orElseGet(() -> jobs.save(new SpeechJob(fingerprint, language, text, now)));
    if (job.getStatus() == JobStatus.FAILED) {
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
