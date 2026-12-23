package de.realap.questlog.speech;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Ein Vorlese-Auftrag. Die Auftragsnummer von MOSS wird gespeichert, bevor irgendetwas anderes
 * passiert: Bricht danach etwas ab, holt der nächste Durchlauf das bezahlte Ergebnis ab, statt neu
 * zu bezahlen.
 */
@Entity
@Table(name = "speech_job")
class SpeechJob {

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long jobId;

  /** Felder auf null zu setzen ist hier Absicht: „gibt es nicht mehr“ steht so in der Spalte. */
  private static final String NULLED = "PMD.NullAssignment";

  /** SHA-256 über Modell, Stimme, Sprache und Text: gleicher Auftrag, gleicher Fingerabdruck. */
  private String fingerprint;

  @Enumerated(EnumType.STRING)
  private Language language;

  private String text;

  @Enumerated(EnumType.STRING)
  private JobStatus status;

  private String taskId;
  private String audioFile;
  private Integer billedCharacters;

  /** Welches Stück des Textes als Nächstes an MOSS geht; 0, solange der Text am Stück passt. */
  private int partIndex;

  /** Wie oft das laufende Stück schon bei MOSS gescheitert ist; ein fertiges Stück setzt zurück. */
  private int attempts;

  private String error;
  private Instant nextAttemptAt;
  private Instant createdAt;
  private Instant updatedAt;

  protected SpeechJob() {
    // Für JPA.
  }

  SpeechJob(String fingerprint, Language language, String text, Instant now) {
    this.fingerprint = fingerprint;
    this.language = language;
    this.text = text;
    this.status = JobStatus.QUEUED;
    this.nextAttemptAt = now;
    this.createdAt = now;
    this.updatedAt = now;
  }

  Long getId() {
    return jobId;
  }

  Language getLanguage() {
    return language;
  }

  String getText() {
    return text;
  }

  JobStatus getStatus() {
    return status;
  }

  String getTaskId() {
    return taskId;
  }

  String getAudioFile() {
    return audioFile;
  }

  Integer getBilledCharacters() {
    return billedCharacters;
  }

  int getPartIndex() {
    return partIndex;
  }

  String getError() {
    return error;
  }

  void sending(Instant now) {
    move(JobStatus.SENDING, now, now);
  }

  void submitted(String number, Instant now) {
    this.taskId = number;
    move(JobStatus.SUBMITTED, now, now);
  }

  void retryAt(JobStatus next, Instant when, String reason, Instant now) {
    this.error = reason;
    move(next, when, now);
  }

  @SuppressWarnings(NULLED) // Fertig heißt: kein Fehler mehr.
  void ready(String file, Integer billed, Instant now) {
    this.audioFile = file;
    this.billedCharacters = add(billed);
    this.error = null;
    move(JobStatus.READY, now, now);
  }

  /**
   * Ein Stück ist geladen, das nächste kann abgeschickt werden. Die abgerechneten Zeichen zählen
   * sich auf, die Auftragsnummer gilt nur fürs erledigte Stück.
   */
  @SuppressWarnings(NULLED) // Das nächste Stück hat noch keine Nummer.
  void partDone(Integer billed, Instant now) {
    this.partIndex++;
    this.attempts = 0;
    this.billedCharacters = add(billed);
    this.taskId = null;
    move(JobStatus.QUEUED, now, now);
  }

  private Integer add(Integer billed) {
    if (billed == null) {
      return billedCharacters;
    }
    return billedCharacters == null ? billed : billedCharacters + billed;
  }

  int getAttempts() {
    return attempts;
  }

  /**
   * MOSS hat das Stück selbst für gescheitert erklärt. Noch einmal abschicken, aber nur dieses
   * Stück: Was schon geladen und bezahlt ist, bleibt stehen.
   */
  @SuppressWarnings(NULLED) // Der nächste Anlauf bekommt eine neue Nummer.
  void taskFailed(String reason, Instant when, Instant now) {
    this.attempts++;
    this.taskId = null;
    this.error = reason;
    move(JobStatus.QUEUED, when, now);
  }

  void stop(JobStatus end, String reason, Instant now) {
    this.error = reason;
    move(end, now, now);
  }

  /** Nach einem Fehler noch einmal von vorn, mit neuem (bezahltem) Auftrag. */
  @SuppressWarnings(NULLED) // Neu anfangen: alte Nummer und alter Fehler weg.
  void requeue(Instant now) {
    this.taskId = null;
    this.error = null;
    this.partIndex = 0;
    this.attempts = 0;
    this.billedCharacters = null;
    move(JobStatus.QUEUED, now, now);
  }

  private void move(JobStatus next, Instant when, Instant now) {
    this.status = next;
    this.nextAttemptAt = when;
    this.updatedAt = now;
  }
}
