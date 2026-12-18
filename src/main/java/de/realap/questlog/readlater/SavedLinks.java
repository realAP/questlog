package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nimmt Links entgegen. Derselbe Link in anderer Schreibweise landet nicht zweimal in der Liste:
 * Entschieden wird das an der einheitlichen Form aus {@link LinkAddress}.
 */
@Service
class SavedLinks {

  static final int MAX_TITLE = 300;

  private final ReadLaterItemRepository repository;
  private final TagCatalog tags;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  SavedLinks(
      ReadLaterItemRepository repository,
      TagCatalog tags,
      ApplicationEventPublisher events,
      Clock clock) {
    this.repository = repository;
    this.tags = tags;
    this.events = events;
    this.clock = clock;
  }

  /** Ergebnis von {@link #save}: der Eintrag und ob er neu ist. */
  record Saved(ReadLaterItem item, boolean created) {}

  /**
   * Speichert einen Link, falls er noch nicht da ist.
   *
   * @param input die eingegebene Adresse, auch ohne {@code https://}
   * @param title ein mitgegebener Titel, darf leer sein
   * @param tagNames Tags für einen neuen Eintrag; bei einem vorhandenen bleiben sie unbeachtet
   * @return der neue oder der bereits vorhandene Eintrag
   * @throws IllegalArgumentException wenn daraus keine Web-Adresse wird
   */
  @Transactional
  Saved save(String input, String title, Collection<String> tagNames) {
    LinkAddress address = LinkAddress.parse(input);
    repository.purgeDeleted(address.normalized());
    Optional<ReadLaterItem> existing = repository.findByNormalizedUrl(address.normalized());
    if (existing.isPresent()) {
      return new Saved(existing.get(), false);
    }
    var item = new ReadLaterItem(address, Instant.now(clock));
    String cleanTitle = clean(title);
    item.setTitle(cleanTitle);
    for (String name : tagNames) {
      tags.named(name).ifPresent(item::addTag);
    }
    repository.save(item);
    events.publishEvent(new ItemSaved(item.getId(), item.getUrl(), cleanTitle != null));
    return new Saved(item, true);
  }

  /** Kürzt und glättet einen Titel; leer wird zu {@code null}. */
  static String clean(String title) {
    if (title == null || title.isBlank()) {
      return null;
    }
    String flat = title.strip().replaceAll("\\s+", " ");
    return flat.length() > MAX_TITLE ? flat.substring(0, MAX_TITLE - 1) + "…" : flat;
  }
}
