package de.realap.questlog.readlater;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.SQLRestriction;

/**
 * Ein gespeicherter Link. Die Adresse steht zweimal darin: so, wie sie hereinkam, und in der
 * einheitlichen Form, an der Read Later Doppelte erkennt.
 *
 * <p>Titel und Hacker-News-Thread laden zwei Listener gleichzeitig nach. {@link DynamicUpdate}
 * schreibt nur die geänderten Spalten, damit keiner das Ergebnis des anderen überschreibt.
 *
 * <p>Gelöschte Einträge bleiben bis zur Nacht stehen, damit „Rückgängig“ geht. {@link
 * SQLRestriction} blendet sie überall aus, wo JPA lädt.
 */
// Eine Zeile der Tabelle; die Spalten für den Artikeltext gehören dazu.
// Viele Spalten und viele kleine Zustände (gelesen, archiviert, Text, Lesezeit); je eine Methode.
// Null heißt in dieser Tabelle überall dasselbe: nichts da, nicht „leer“.
@SuppressWarnings({"PMD.TooManyFields", "PMD.TooManyMethods", "PMD.NullAssignment"})
@Entity
@DynamicUpdate
@SQLRestriction("deleted_at is null")
@Table(name = "read_later_item")
class ReadLaterItem {

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long itemId;

  private String url;

  @Column(name = "normalized_url")
  private String normalizedUrl;

  private String title;

  @Column(name = "saved_at")
  private Instant savedAt;

  @Column(name = "read_at")
  private Instant readAt;

  @Column(name = "archived_at")
  private Instant archivedAt;

  @Column(name = "hn_url")
  private String hnUrl;

  @Column(name = "hn_comments")
  private Integer hnComments;

  @Column(name = "deleted_at")
  private Instant deletedAt;

  @Column(name = "content_snapshot")
  private String articleText;

  @Column(name = "estimated_minutes")
  private Integer readingMinutes;

  @Enumerated(EnumType.STRING)
  @Column(name = "text_status")
  private TextStatus textStatus;

  @Column(name = "text_note")
  private String textNote;

  @Column(name = "text_attempts")
  private int textAttempts;

  @Column(columnDefinition = "text")
  private String pastedText;

  /** Was Claude für diesen Eintrag gekostet hat, in Mikro-Dollar. */
  private long kiCostMicros;

  /** Kurzfassung des Artikels, von der KI; null heißt: steht noch aus. */
  @Column(columnDefinition = "text")
  private String summary;

  /** Wie oft das Zusammenfassen schon scheiterte. */
  private int summaryAttempts;

  /** Welche Fassung des Prompts die Kurzfassung geschrieben hat. */
  private String summaryVersion;

  /** Was der Leser von der Kurzfassung hält: GOOD, BAD oder nichts. */
  private String summaryVote;

  /** Was ihn daran stört oder gefällt, in eigenen Worten. */
  @Column(columnDefinition = "text")
  private String summaryComment;

  private Instant summaryRatedAt;

  private String language;

  // Hibernate tauscht die Menge beim Laden aus, deshalb nicht final.
  @SuppressWarnings("PMD.ImmutableField")
  @ManyToMany
  @JoinTable(
      name = "read_later_item_tag",
      joinColumns = @JoinColumn(name = "item_id"),
      inverseJoinColumns = @JoinColumn(name = "tag_id"))
  private Set<TagEntity> tags = new HashSet<>();

  protected ReadLaterItem() {
    // für JPA
  }

  ReadLaterItem(LinkAddress address, Instant savedAt) {
    this.url = address.original();
    this.normalizedUrl = address.normalized();
    this.savedAt = savedAt;
  }

  Long getId() {
    return itemId;
  }

  String getUrl() {
    return url;
  }

  String getNormalizedUrl() {
    return normalizedUrl;
  }

  /** Die Adresse zum Öffnen und Abrufen: wie eingegeben, falls vollständig, sonst einheitlich. */
  String getOpenUrl() {
    return url.contains("://") ? url : normalizedUrl;
  }

  /** Zieht auf eine andere Adresse um, etwa vom Hacker-News-Thread auf den verlinkten Artikel. */
  void moveTo(LinkAddress address) {
    this.url = address.original();
    this.normalizedUrl = address.normalized();
  }

  String getTitle() {
    return title;
  }

  void setTitle(String newTitle) {
    this.title = newTitle;
  }

  Instant getSavedAt() {
    return savedAt;
  }

  boolean isRead() {
    return readAt != null;
  }

  void markRead(Instant moment) {
    this.readAt = moment;
  }

  // Ungelesen heißt: kein Zeitpunkt. Genau so steht es in der Tabelle.
  void markUnread() {
    this.readAt = null;
  }

  void delete(Instant moment) {
    this.deletedAt = moment;
  }

  boolean isArchived() {
    return archivedAt != null;
  }

  String getHnUrl() {
    return hnUrl;
  }

  Integer getHnComments() {
    return hnComments;
  }

  void linkHackerNews(String threadUrl, Integer comments) {
    this.hnUrl = threadUrl;
    this.hnComments = comments;
  }

  /** Die Tags, nach Namen sortiert. */
  List<TagEntity> getTags() {
    return tags.stream()
        .sorted(Comparator.comparing(TagEntity::getName, String::compareToIgnoreCase))
        .toList();
  }

  /** Die Namen der Tags, sortiert. */
  List<String> getTagNames() {
    return getTags().stream().map(TagEntity::getName).toList();
  }

  boolean hasTag(String name) {
    return tags.stream().anyMatch(tag -> tag.getName().equalsIgnoreCase(name));
  }

  void addTag(TagEntity tag) {
    tags.add(tag);
  }

  void removeTag(TagEntity tag) {
    tags.remove(tag);
  }

  /** Artikel oder Video, abgeleitet aus der einheitlichen Adresse. */
  ItemKind getKind() {
    return ItemKind.from(normalizedUrl);
  }

  /** Der herausgezogene Artikeltext, falls es ihn gibt. */
  String getArticleText() {
    return articleText;
  }

  /** Lesezeit in Minuten, falls bekannt. */
  Integer getReadingMinutes() {
    return readingMinutes;
  }

  TextStatus getTextStatus() {
    return textStatus;
  }

  String getTextNote() {
    return textNote;
  }

  /** Sprache des Artikels als ISO-Code, falls erkannt. */
  String getLanguage() {
    return language;
  }

  /** Merkt sich das Ergebnis. */
  void storeText(TextStatus status, String text, String lang, String note, Integer minutes) {
    this.textStatus = status;
    this.articleText = text;
    this.language = lang;
    this.textNote = note;
    this.readingMinutes = minutes;
  }

  /**
   * Zählt einen Fehlschlag.
   *
   * @return ob damit alle Versuche aufgebraucht sind
   */
  boolean failedText(int maxAttempts) {
    textAttempts++;
    return textAttempts >= maxAttempts;
  }

  int getTextAttempts() {
    return textAttempts;
  }

  String getPastedText() {
    return pastedText;
  }

  long getKiCostMicros() {
    return kiCostMicros;
  }

  String getSummary() {
    return summary;
  }

  int getSummaryAttempts() {
    return summaryAttempts;
  }

  /** Die Kurzfassung ist da. */
  void summarized(String text, String version) {
    this.summary = text;
    this.summaryVersion = version;
  }

  String getSummaryVersion() {
    return summaryVersion;
  }

  String getSummaryVote() {
    return summaryVote;
  }

  String getSummaryComment() {
    return summaryComment;
  }

  Instant getSummaryRatedAt() {
    return summaryRatedAt;
  }

  /**
   * Rückmeldung zur Kurzfassung. Derselbe Daumen noch einmal nimmt ihn zurück, damit ein Fehlgriff
   * kein Drama ist. Was nicht mitkommt, bleibt stehen: Ein Daumen löscht keine Anmerkung und
   * umgekehrt.
   *
   * @param vote „GOOD“ oder „BAD“ zum Umschalten; {@code null} lässt den Daumen, wie er ist
   * @param comment die Anmerkung; {@code null} lässt sie stehen, leer löscht sie
   */
  void rateSummary(String vote, String comment, Instant now) {
    if (vote != null) {
      this.summaryVote = vote.equals(summaryVote) ? null : vote;
    }
    if (comment != null) {
      this.summaryComment = comment.isBlank() ? null : comment.strip();
    }
    this.summaryRatedAt = summaryVote == null && summaryComment == null ? null : now;
  }

  /** Es hat nicht geklappt; nach genug Versuchen bleibt der Eintrag ohne Kurzfassung. */
  void failedSummary() {
    this.summaryAttempts++;
  }

  /** Jeder Claude-Durchlauf kommt dazu: holen, putzen, jeder übersetzte Abschnitt. */
  void spentOnKi(double dollars) {
    this.kiCostMicros += Math.round(dollars * 1_000_000);
  }

  /** Der User hat Text eingefügt: Der wird geputzt und ersetzt, was bisher da war. */
  void pasteText(String raw) {
    this.pastedText = raw;
    retryText();
  }

  /** Von vorn: Der nächste Durchlauf holt den Text neu, als wäre nie etwas versucht worden. */
  void retryText() {
    this.textStatus = null;
    this.textNote = null;
    this.textAttempts = 0;
  }

  /** Der eingefügte Text ist verarbeitet, egal wie es ausging. */
  void pastedHandled() {
    this.pastedText = null;
  }
}
