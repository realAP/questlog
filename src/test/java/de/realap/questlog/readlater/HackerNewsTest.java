package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Zuordnung zum Hacker-News-Thread mit aufgezeichneten Antworten der Algolia-Suche. */
class HackerNewsTest {

  private static final String SEARCH = "/api/v1/search";
  private static final String JSON = "application/json";
  private static final String THREAD = "https://news.ycombinator.com/item?id=41000002";

  // Gekürzt aus einer echten Antwort von hn.algolia.com/api/v1/search
  private static final String HITS =
      """
      {"hits":[
        {"objectID":"41000001","title":"Back to Postgres","url":"https://www.blog.dev/queue/","num_comments":12},
        {"objectID":"41000002","title":"Queue to Postgres","url":"https://blog.dev/queue?utm_source=hn","num_comments":214},
        {"objectID":"41000003","title":"Something else","url":"https://blog.dev/queue-two","num_comments":999}
      ],"nbHits":3}
      """;
  private static final String STORY =
      """
      {"hits":[{"objectID":"41000002","title":"Queue to Postgres","url":"https://blog.dev/queue","num_comments":214}]}
      """;

  private StubServer server;
  private ReadLaterProperties properties;
  private HackerNews hackerNews;

  @BeforeEach
  void start() throws IOException {
    server = StubServer.start();
    properties =
        new ReadLaterProperties(
            "",
            true,
            true,
            Duration.ofDays(45),
            URI.create(server.url("/api/v1")),
            Duration.ofMillis(500));
    hackerNews = new HackerNews(properties);
  }

  @AfterEach
  void stop() {
    server.close();
  }

  @Test
  void findsTheMostDiscussedStoryForTheSameAddress() {
    server.answer(SEARCH, 200, JSON, HITS);

    var story = hackerNews.discussionOf(LinkAddress.parse("https://blog.dev/queue")).orElseThrow();

    assertThat(story.threadUrl()).isEqualTo(THREAD);
    assertThat(story.comments()).isEqualTo(214);
    assertThat(server.received().getFirst())
        .contains("restrictSearchableAttributes=url")
        .contains("query=blog.dev%2Fqueue");
  }

  @Test
  void noMatchingStoryGivesNothing() {
    server.answer(SEARCH, 200, JSON, "{\"hits\":[]}");

    assertThat(hackerNews.discussionOf(LinkAddress.parse("https://blog.dev/neu"))).isEmpty();
  }

  @Test
  void anOutageGivesNothing() {
    server.answer(SEARCH, 503, "text/plain", "kaputt");

    assertThat(hackerNews.discussionOf(LinkAddress.parse("https://blog.dev/queue"))).isEmpty();
  }

  @Test
  void recognisesThreadLinks() {
    assertThat(HackerNews.threadId(THREAD)).contains("41000002");
    assertThat(HackerNews.threadId("news.ycombinator.com/item?id=7")).contains("7");
    assertThat(HackerNews.threadId("https://blog.dev/item?id=7")).isEmpty();
  }

  @Test
  void savedThreadMovesToTheArticleAndKeepsTheThread() {
    server.answer(SEARCH, 200, JSON, STORY);
    var item = new ReadLaterItem(LinkAddress.parse(THREAD), Instant.now());
    var linker = new HackerNewsLinker(hackerNews, mock(ReadLaterItemRepository.class), properties);

    linker.link(item);

    assertThat(item.getNormalizedUrl()).isEqualTo("https://blog.dev/queue");
    assertThat(item.getTitle()).isEqualTo("Queue to Postgres");
    assertThat(item.getHnUrl()).isEqualTo(THREAD);
    assertThat(item.getHnComments()).isEqualTo(214);
    assertThat(server.received().getFirst()).contains("tags=story_41000002");
  }
}
