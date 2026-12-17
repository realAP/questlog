package de.realap.questlog.readlater;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.http.HttpClient;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Fragt die Algolia-Suche von Hacker News, ob ein Link dort diskutiert wurde. Ohne KI, nur über die
 * Adresse. Ist Algolia nicht erreichbar, gibt es eben keinen Thread.
 */
@Component
class HackerNews {

  static final String THREAD_BASE = "https://news.ycombinator.com/item?id=";
  private static final Logger LOG = LoggerFactory.getLogger(HackerNews.class);
  private static final Pattern THREAD_URL =
      Pattern.compile("^(?:https?://)?news\\.ycombinator\\.com/item\\?(?:.*&)?id=(\\d+).*$");
  private static final String TAGS = "tags";

  private final RestClient client;

  HackerNews(ReadLaterProperties properties) {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(properties.fetchTimeout()).build());
    factory.setReadTimeout(properties.fetchTimeout());
    this.client =
        RestClient.builder()
            .baseUrl(properties.hackerNewsApi().toString())
            .requestFactory(factory)
            .defaultHeader("User-Agent", PageFetcher.USER_AGENT)
            .build();
  }

  /**
   * Eine Story auf Hacker News.
   *
   * @param storyId Kennung des Threads
   * @param url der verlinkte Artikel; fehlt bei „Ask HN“
   * @param title Titel der Story
   * @param comments Zahl der Kommentare
   */
  record Story(String storyId, String url, String title, int comments) {

    String threadUrl() {
      return THREAD_BASE + storyId;
    }
  }

  /** Ein Treffer, wie Algolia ihn liefert. */
  record Hit(
      @JsonProperty("objectID") String objectId,
      String url,
      String title,
      @JsonProperty("num_comments") Integer comments) {

    Story story() {
      return new Story(objectId, url, title, comments == null ? 0 : comments);
    }
  }

  /** Die Antwort der Suche. */
  record Result(List<Hit> hits) {}

  /** Ob die Adresse selbst ein Thread auf Hacker News ist. */
  static boolean isThread(String url) {
    return threadId(url).isPresent();
  }

  static Optional<String> threadId(String url) {
    if (url == null) {
      return Optional.empty();
    }
    Matcher match = THREAD_URL.matcher(url.strip().replaceFirst("(?i)^(https?://)www\\.", "$1"));
    return match.matches() ? Optional.of(match.group(1)) : Optional.empty();
  }

  /** Die Story zu einem Thread. */
  Optional<Story> story(String storyId) {
    return search(Map.of(TAGS, "story_" + storyId)).stream().findFirst();
  }

  /**
   * Die meistdiskutierte Story, die auf diese Adresse zeigt.
   *
   * @param address der gespeicherte Link
   */
  Optional<Story> discussionOf(LinkAddress address) {
    String query = address.normalized().replaceFirst("^https://", "");
    return search(
            Map.of(
                "query",
                query,
                "restrictSearchableAttributes",
                "url",
                TAGS,
                "story",
                "hitsPerPage",
                "20"))
        .stream()
        .filter(story -> sameAddress(story.url(), address))
        .max(Comparator.comparingInt(Story::comments));
  }

  private List<Story> search(Map<String, String> parameters) {
    try {
      Result result =
          client
              .get()
              .uri(uri -> {
                uri.path("/search");
                parameters.keySet().forEach(name -> uri.queryParam(name, "{" + name + "}"));
                return uri.build(parameters);
              })
              .retrieve()
              .body(Result.class);
      return result == null || result.hits() == null
          ? List.of()
          : result.hits().stream().filter(Objects::nonNull).map(Hit::story).toList();
    } catch (RestClientException e) {
      if (LOG.isInfoEnabled()) {
        LOG.info("Hacker News nicht erreichbar: {}", e.getClass().getSimpleName());
      }
      return List.of();
    }
  }

  private static boolean sameAddress(String url, LinkAddress address) {
    return LinkAddresses.tryParse(url)
        .map(found -> found.normalized().equals(address.normalized()))
        .orElse(false);
  }
}
