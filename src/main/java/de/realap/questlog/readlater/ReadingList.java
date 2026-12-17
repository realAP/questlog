package de.realap.questlog.readlater;

import jakarta.persistence.criteria.Predicate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Die Leseliste: was gerade ansteht, was im Archiv liegt, Suche und Tag-Filter, Gelesen markieren.
 */
@Service
class ReadingList {

  private static final Logger LOG = LoggerFactory.getLogger(ReadingList.class);
  private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "savedAt", "itemId");

  private final ReadLaterItemRepository repository;
  private final ReadLaterProperties properties;
  private final Clock clock;

  ReadingList(ReadLaterItemRepository repository, ReadLaterProperties properties, Clock clock) {
    this.repository = repository;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Wonach die Liste gefragt wird.
   *
   * @param text Suchbegriff im Titel; ist er gesetzt, wird in allen Einträgen gesucht
   * @param tag Name eines Tags, nach dem gefiltert wird; leer heißt kein Filter
   * @param shelf welche Ablage ohne Suchbegriff gezeigt wird
   */
  record Request(String text, String tag, Shelf shelf) {

    boolean searching() {
      return text != null && !text.isBlank();
    }

    boolean filtering() {
      return tag != null && !tag.isBlank();
    }
  }

  /** Ein Tag mit der Zahl der Einträge in der aktuellen Ansicht. */
  record TagCount(String name, int count) {}

  /**
   * Was die Liste zeigt.
   *
   * @param items die Einträge nach Suche und Filter, Neueste zuerst
   * @param baseCount wie viele es ohne Tag-Filter wären
   * @param tags die Tags in der Ansicht ohne Filter, meistbenutzte zuerst
   * @param activeTag der Filter in der gespeicherten Schreibweise, sonst {@code null}
   * @param openCount alle ungelesenen, nicht archivierten Einträge
   * @param archiveCount alle archivierten, ungelesenen Einträge
   */
  record View(
      List<ReadLaterItem> items,
      int baseCount,
      List<TagCount> tags,
      String activeTag,
      long openCount,
      long archiveCount) {}

  @Transactional(readOnly = true)
  View show(Request request) {
    List<ReadLaterItem> base = repository.findAll(baseQuery(request), NEWEST_FIRST);
    List<TagCount> tags = countTags(base);
    String active =
        request.filtering()
            ? tags.stream()
                .map(TagCount::name)
                .filter(name -> name.equalsIgnoreCase(request.tag().strip()))
                .findFirst()
                .orElse(request.tag().strip())
            : null;
    List<ReadLaterItem> shown =
        active == null ? base : base.stream().filter(item -> item.hasTag(active)).toList();
    if (active != null && tags.stream().noneMatch(count -> count.name().equals(active))) {
      tags = Stream.concat(Stream.of(new TagCount(active, 0)), tags.stream()).toList();
    }
    return new View(
        shown,
        base.size(),
        tags,
        active,
        repository.countByReadAtIsNullAndArchivedAtIsNull(),
        repository.countByReadAtIsNullAndArchivedAtIsNotNull());
  }

  @Transactional(readOnly = true)
  ReadLaterItem get(long itemId) {
    ReadLaterItem item = find(itemId);
    item.getTags();
    return item;
  }

  @Transactional(readOnly = true)
  long openCount() {
    return repository.countByReadAtIsNullAndArchivedAtIsNull();
  }

  @Transactional
  void markRead(long itemId) {
    ReadLaterItem item = find(itemId);
    if (!item.isRead()) {
      item.markRead(Instant.now(clock));
    }
  }

  @Transactional
  void markUnread(long itemId) {
    find(itemId).markUnread();
  }

  /** Legt einmal in der Nacht beiseite, was lange ungelesen blieb. */
  @Scheduled(cron = "0 15 3 * * *")
  @Transactional
  void archiveStale() {
    Instant now = Instant.now(clock);
    int moved = repository.archiveSavedBefore(now.minus(properties.archiveAfter()), now);
    if (moved > 0) {
      LOG.info("{} lange ungelesene Einträge ins Archiv gelegt", moved);
    }
  }

  private ReadLaterItem find(long itemId) {
    return repository.findById(itemId).orElseThrow(() -> new NotFound("Eintrag " + itemId));
  }

  private static Specification<ReadLaterItem> baseQuery(Request request) {
    List<String> words =
        request.searching()
            ? Arrays.stream(request.text().strip().toLowerCase(Locale.ROOT).split("\\s+")).toList()
            : List.of();
    Shelf shelf = request.shelf() == null ? Shelf.OPEN : request.shelf();
    return (root, query, cb) -> {
      List<Predicate> rules = new ArrayList<>();
      if (words.isEmpty()) {
        rules.add(cb.isNull(root.get("readAt")));
        rules.add(
            shelf == Shelf.OPEN
                ? cb.isNull(root.get("archivedAt"))
                : cb.isNotNull(root.get("archivedAt")));
      }
      for (String word : words) {
        rules.add(cb.like(cb.lower(root.get("title")), "%" + escape(word) + "%", '\\'));
      }
      return cb.and(rules.toArray(Predicate[]::new));
    };
  }

  private static String escape(String word) {
    return word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }

  private static List<TagCount> countTags(List<ReadLaterItem> items) {
    return items.stream()
        .flatMap(item -> item.getTagNames().stream())
        .collect(Collectors.groupingBy(name -> name, Collectors.summingInt(name -> 1)))
        .entrySet()
        .stream()
        .map(entry -> new TagCount(entry.getKey(), entry.getValue()))
        .sorted(
            Comparator.comparingInt(TagCount::count)
                .reversed()
                .thenComparing(TagCount::name, String::compareToIgnoreCase))
        .toList();
  }
}
