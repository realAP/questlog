package de.realap.questlog.readlater;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Ordnet nach dem Speichern den Hacker-News-Thread zu. Wurde ein Thread selbst gespeichert, zieht
 * der Eintrag auf den verlinkten Artikel um, sofern der nicht schon in der Liste steht.
 */
@Component
class HackerNewsLinker {

  private final HackerNews hackerNews;
  private final ReadLaterItemRepository items;
  private final ReadLaterProperties properties;

  HackerNewsLinker(
      HackerNews hackerNews, ReadLaterItemRepository items, ReadLaterProperties properties) {
    this.hackerNews = hackerNews;
    this.items = items;
    this.properties = properties;
  }

  @ApplicationModuleListener
  void onSaved(ItemSaved event) {
    if (properties.lookups()) {
      items.findById(event.itemId()).ifPresent(this::link);
    }
  }

  /** Sucht den Thread zum Eintrag und trägt ihn ein. */
  void link(ReadLaterItem item) {
    var threadId = HackerNews.threadId(item.getUrl());
    if (threadId.isPresent()) {
      hackerNews.story(threadId.get()).ifPresent(story -> adoptStory(item, story));
      return;
    }
    hackerNews
        .discussionOf(LinkAddress.parse(item.getNormalizedUrl()))
        .ifPresent(story -> item.linkHackerNews(story.threadUrl(), story.comments()));
  }

  private void adoptStory(ReadLaterItem item, HackerNews.Story story) {
    item.linkHackerNews(story.threadUrl(), story.comments());
    if (item.getTitle() == null) {
      item.setTitle(SavedLinks.clean(story.title()));
    }
    LinkAddresses.tryParse(story.url())
        .filter(article -> items.findByNormalizedUrl(article.normalized()).isEmpty())
        .ifPresent(item::moveTo);
  }
}
