package de.realap.questlog.readlater;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;

/**
 * Ein frei vergebener Tag. Der Name ist eindeutig, Groß- und Kleinschreibung zählen dabei nicht.
 */
@Entity
@Table(name = "tag")
class TagEntity {

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long tagId;

  private String name;

  // Hibernate tauscht die Menge beim Laden aus, deshalb nicht final.
  @SuppressWarnings("PMD.ImmutableField")
  @ManyToMany(mappedBy = "tags")
  private Set<ReadLaterItem> items = new HashSet<>();

  protected TagEntity() {
    // für JPA
  }

  TagEntity(String name) {
    this.name = name;
  }

  Long getId() {
    return tagId;
  }

  String getName() {
    return name;
  }

  void rename(String newName) {
    this.name = newName;
  }

  /** Die Einträge mit diesem Tag; nur lesen, zugeordnet wird über {@link ReadLaterItem}. */
  Set<ReadLaterItem> getItems() {
    return Set.copyOf(items);
  }
}
