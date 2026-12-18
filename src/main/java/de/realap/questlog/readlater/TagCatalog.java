package de.realap.questlog.readlater;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Alle Tags: anlegen, zählen, umbenennen, zusammenführen, löschen. Ein Name, den es in anderer
 * Schreibweise schon gibt, landet beim vorhandenen Tag; so entstehen „Postgres“ und „postgres“ nie
 * nebeneinander.
 */
@Service
class TagCatalog {

  static final int MAX_NAME = 40;

  private final TagRepository repository;
  private final ReadLaterItemRepository items;

  TagCatalog(TagRepository repository, ReadLaterItemRepository items) {
    this.repository = repository;
    this.items = items;
  }

  /** Ein Tag mit der Zahl seiner Einträge. */
  record Usage(long tagId, String name, int count) {}

  /** Was beim Löschen eines Tags verloren ging, damit „Rückgängig“ es wiederherstellen kann. */
  record Removed(String name, List<Long> itemIds) {}

  /** Findet den Tag zu einem Namen oder legt ihn an; ein leerer Name ergibt nichts. */
  @Transactional
  Optional<TagEntity> named(String raw) {
    String name = clean(raw);
    if (name == null) {
      return Optional.empty();
    }
    return Optional.of(
        repository
            .findByNameIgnoreCase(name)
            .orElseGet(() -> repository.save(new TagEntity(name))));
  }

  /** Alle Tags, die meistbenutzten zuerst. */
  @Transactional(readOnly = true)
  List<Usage> usage() {
    return repository.findAllBy().stream()
        .map(tag -> new Usage(tag.getId(), tag.getName(), tag.getItems().size()))
        .sorted(
            Comparator.comparingInt(Usage::count)
                .reversed()
                .thenComparing(Usage::name, String::compareToIgnoreCase))
        .toList();
  }

  /** Alle Namen, alphabetisch; für die Vorschläge beim Tippen. */
  @Transactional(readOnly = true)
  List<String> names() {
    return repository.findAll().stream()
        .map(TagEntity::getName)
        .sorted(String::compareToIgnoreCase)
        .toList();
  }

  /**
   * Benennt einen Tag um. Gibt es den neuen Namen schon bei einem anderen Tag, werden beide
   * zusammengeführt: Die Einträge bekommen den vorhandenen Tag, doppelt wird dabei nichts.
   *
   * @return der Name, unter dem der Tag danach steht
   */
  @Transactional
  String rename(long tagId, String raw) {
    String name = clean(raw);
    TagEntity tag = find(tagId);
    if (name == null) {
      return tag.getName();
    }
    Optional<TagEntity> other = otherNamed(tagId, name);
    if (other.isEmpty()) {
      tag.rename(name);
      return name;
    }
    TagEntity target = other.get();
    for (ReadLaterItem item : tag.getItems()) {
      item.removeTag(tag);
      item.addTag(target);
    }
    repository.delete(tag);
    return target.getName();
  }

  /** Ob es den Namen schon bei einem anderen Tag gibt; dann führt Umbenennen zusammen. */
  @Transactional(readOnly = true)
  boolean wouldMerge(long tagId, String raw) {
    String name = clean(raw);
    return name != null && otherNamed(tagId, name).isPresent();
  }

  /** Löscht einen Tag und nimmt ihn allen Einträgen weg. */
  @Transactional
  Removed delete(long tagId) {
    TagEntity tag = find(tagId);
    Set<ReadLaterItem> tagged = tag.getItems();
    List<Long> ids = tagged.stream().map(ReadLaterItem::getId).sorted().toList();
    tagged.forEach(item -> item.removeTag(tag));
    repository.delete(tag);
    return new Removed(tag.getName(), ids);
  }

  /** Macht {@link #delete} rückgängig, soweit die Einträge noch da sind. */
  @Transactional
  void restore(String name, List<Long> itemIds) {
    named(name).ifPresent(tag -> items.findAllById(itemIds).forEach(item -> item.addTag(tag)));
  }

  private TagEntity find(long tagId) {
    return repository.findById(tagId).orElseThrow(() -> new NotFound("Tag " + tagId));
  }

  private Optional<TagEntity> otherNamed(long tagId, String name) {
    return repository.findByNameIgnoreCase(name).filter(found -> !found.getId().equals(tagId));
  }

  /** Glättet einen Namen; leer wird zu {@code null}. */
  static String clean(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    String flat = raw.strip().replaceAll("\\s+", " ");
    return flat.length() > MAX_NAME ? flat.substring(0, MAX_NAME) : flat;
  }
}
