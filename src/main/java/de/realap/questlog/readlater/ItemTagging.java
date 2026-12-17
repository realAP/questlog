package de.realap.questlog.readlater;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tags an einem einzelnen Eintrag: geben und wegnehmen. */
@Service
class ItemTagging {

  private final TagCatalog catalog;
  private final TagRepository tags;
  private final ReadLaterItemRepository items;

  ItemTagging(TagCatalog catalog, TagRepository tags, ReadLaterItemRepository items) {
    this.catalog = catalog;
    this.tags = tags;
    this.items = items;
  }

  /**
   * Gibt einem Eintrag einen Tag; einen vorhandenen in seiner gespeicherten Schreibweise.
   *
   * @return die Tags des Eintrags danach
   */
  @Transactional
  List<String> add(long itemId, String name) {
    ReadLaterItem item = item(itemId);
    catalog.named(name).ifPresent(item::addTag);
    return item.getTagNames();
  }

  /**
   * Nimmt einem Eintrag einen Tag. Der Tag selbst bleibt, auch wenn ihn niemand mehr benutzt.
   *
   * @return die Tags des Eintrags danach
   */
  @Transactional
  List<String> remove(long itemId, String name) {
    ReadLaterItem item = item(itemId);
    String clean = TagCatalog.clean(name);
    if (clean != null) {
      tags.findByNameIgnoreCase(clean).ifPresent(item::removeTag);
    }
    return item.getTagNames();
  }

  private ReadLaterItem item(long itemId) {
    return items.findById(itemId).orElseThrow(() -> new NotFound("Eintrag " + itemId));
  }
}
