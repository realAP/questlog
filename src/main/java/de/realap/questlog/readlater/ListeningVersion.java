package de.realap.questlog.readlater;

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
 * Eine Fassung zum Vorlesen: das Original oder die deutsche Übersetzung (#91). Jede hat ihr eigenes
 * Audio und merkt sich, wo man beim Hören war.
 */
@Entity
@Table(name = "read_later_version")
class ListeningVersion {

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long versionId;

  @Column(name = "item_id")
  private long itemId;

  @Enumerated(EnumType.STRING)
  private VersionKind kind;

  @Enumerated(EnumType.STRING)
  private VersionStatus status;

  /** Die Übersetzung, so weit sie ist; beim Original leer, der Text steht am Eintrag. */
  private String text;

  @Column(name = "sections_done")
  private int sectionsDone;

  @Column(name = "sections_total")
  private int sectionsTotal;

  private int attempts;

  @Column(name = "speech_job_id")
  private Long speechJobId;

  @Column(name = "listen_seconds")
  private int listenSeconds;

  @Column(name = "chosen_at")
  private Instant chosenAt;

  protected ListeningVersion() {
    // für JPA
  }

  private ListeningVersion(long itemId, VersionKind kind, VersionStatus status, Instant now) {
    this.itemId = itemId;
    this.kind = kind;
    this.status = status;
    this.chosenAt = now;
  }

  /** Das Original: sofort fertig, das Audio wird gleich angestoßen. */
  static ListeningVersion original(long itemId, long jobId, Instant now) {
    var version = new ListeningVersion(itemId, VersionKind.ORIGINAL, VersionStatus.READY, now);
    version.speechJobId = jobId;
    return version;
  }

  /** Die Übersetzung: wird in {@code sections} Abschnitten übersetzt. */
  static ListeningVersion german(long itemId, int sections, Instant now) {
    var version = new ListeningVersion(itemId, VersionKind.GERMAN, VersionStatus.TRANSLATING, now);
    version.sectionsTotal = sections;
    return version;
  }

  Long getId() {
    return versionId;
  }

  long getItemId() {
    return itemId;
  }

  VersionKind getKind() {
    return kind;
  }

  VersionStatus getStatus() {
    return status;
  }

  String getText() {
    return text;
  }

  int getSectionsDone() {
    return sectionsDone;
  }

  int getSectionsTotal() {
    return sectionsTotal;
  }

  Long getSpeechJobId() {
    return speechJobId;
  }

  int getListenSeconds() {
    return listenSeconds;
  }

  void choose(Instant now) {
    this.chosenAt = now;
  }

  void listenedTo(int seconds) {
    this.listenSeconds = Math.max(0, seconds);
  }

  /** Hängt einen übersetzten Abschnitt an. */
  void translated(String section) {
    this.text = text == null ? section : text + "\n\n" + section;
    this.sectionsDone++;
    this.attempts = 0;
  }

  boolean fullyTranslated() {
    return sectionsDone >= sectionsTotal;
  }

  /** Text fertig, das Audio läuft unter dieser Nummer. */
  void speaking(long jobId) {
    this.speechJobId = jobId;
    this.status = VersionStatus.READY;
  }

  /**
   * Zählt einen Fehlschlag beim Übersetzen.
   *
   * @return ob damit alle Versuche aufgebraucht sind
   */
  boolean failedSection(int maxAttempts) {
    attempts++;
    if (attempts >= maxAttempts) {
      status = VersionStatus.FAILED;
      return true;
    }
    return false;
  }

  /** Nach einem Fehlschlag noch einmal übersetzen, ab dem Abschnitt, der fehlt. */
  void retryTranslation() {
    this.attempts = 0;
    this.status = VersionStatus.TRANSLATING;
  }
}
