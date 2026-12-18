package de.realap.questlog.readlater;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
  @SuppressWarnings("PMD.NullAssignment")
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
}
