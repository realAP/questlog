package de.realap.questlog.readlater;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Lädt nach dem Speichern den Titel nach: aus {@code og:title}, sonst aus {@code <title>}. Bei
 * YouTube fragt er oEmbed, weil die Seite selbst in Europa oft nur einen Einwilligungsdialog zeigt.
 * Klappt das nicht, bleibt der Eintrag einfach ohne Titel.
 */
@Component
class TitleLoader {

  private final PageFetcher fetcher;
  private final ReadLaterItemRepository items;
  private final ReadLaterProperties properties;
  private final ObjectMapper json;

  TitleLoader(
      PageFetcher fetcher,
      ReadLaterItemRepository items,
      ReadLaterProperties properties,
      ObjectMapper json) {
    this.fetcher = fetcher;
    this.items = items;
    this.properties = properties;
    this.json = json;
  }

  @ApplicationModuleListener
  void onSaved(ItemSaved event) {
    if (!properties.lookups() || event.withTitle() || HackerNews.isThread(event.url())) {
      return;
    }
    items
        .findById(event.itemId())
        .filter(item -> item.getTitle() == null)
        .ifPresent(item -> titleOf(item).ifPresent(item::setTitle));
  }

  /** Den Titel der Seite hinter einem Eintrag. */
  Optional<String> titleOf(ReadLaterItem item) {
    URI page = URI.create(item.getOpenUrl());
    if (item.getKind() == ItemKind.VIDEO) {
      return youtubeTitle(URI.create(item.getNormalizedUrl()));
    }
    return fetcher.html(page).map(TitleLoader::titleIn).map(SavedLinks::clean);
  }

  static String titleIn(Document document) {
    for (String query : new String[] {"meta[property=og:title]", "meta[name=twitter:title]"}) {
      Element meta = document.selectFirst(query);
      if (meta != null && !meta.attr("content").isBlank()) {
        return meta.attr("content");
      }
    }
    return document.title();
  }

  private Optional<String> youtubeTitle(URI video) {
    URI oembed =
        URI.create(
            "https://www.youtube.com/oembed?format=json&url="
                + URLEncoder.encode(video.toString(), StandardCharsets.UTF_8));
    return fetcher
        .body(oembed, "application/json")
        .flatMap(this::readJson)
        .map(node -> node.path("title"))
        .filter(JsonNode::isString)
        .map(JsonNode::asString)
        .map(SavedLinks::clean);
  }

  private Optional<JsonNode> readJson(byte[] bytes) {
    try {
      return Optional.of(json.readTree(bytes));
    } catch (JacksonException e) {
      return Optional.empty();
    }
  }
}
