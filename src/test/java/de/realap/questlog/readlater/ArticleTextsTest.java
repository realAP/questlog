package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import de.realap.questlog.PostgresContainerConfig;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Artikeltext und Lesezeit über den KI-Container, hier ein Stub. */
@SpringBootTest
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class ArticleTextsTest {

  private static final String JSON = "application/json";
  private static final String EXTRACT = "/extract";
  private static StubServer container;

  @Autowired private ArticleTexts texts;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private ReadLaterTestData data;

  @DynamicPropertySource
  static void kiContainer(DynamicPropertyRegistry registry) throws IOException {
    container = StubServer.start();
    registry.add("questlog.ki.url", () -> container.url(""));
    registry.add("questlog.ki.delay", () -> "0s");
    registry.add("questlog.ki.tick", () -> "PT1H");
  }

  @AfterAll
  static void stop() {
    container.close();
  }

  @BeforeEach
  void clear() {
    data.clear();
  }

  private long save(String url) {
    return links.save(url, "Titel", List.of()).item().getId();
  }

  @Test
  void storesTextLanguageAndReadingTime() {
    String words = "Wort ".repeat(1000).strip();
    container.answer(
        EXTRACT,
        200,
        JSON,
        "{\"status\":\"ok\",\"text\":\"" + words + "\",\"language\":\"de\",\"note\":null}");
    long itemId = save("https://blog.dev/lang");

    assertThat(texts.next()).isTrue();

    ReadLaterItem item = items.findById(itemId).orElseThrow();
    assertThat(item.getTextStatus()).isEqualTo(TextStatus.COMPLETE);
    assertThat(item.getArticleText()).isEqualTo(words);
    assertThat(item.getLanguage()).isEqualTo("de");
    assertThat(item.getReadingMinutes()).isEqualTo(5);
    assertThat(texts.next()).isFalse();
  }

  @Test
  void keepsThePaywallNote() {
    container.answer(
        EXTRACT,
        200,
        JSON,
        "{\"status\":\"partial\",\"text\":\"Nur der Vorspann.\",\"language\":\"de\","
            + "\"note\":\"Bezahlschranke nach dem Vorspann\"}");
    long itemId = save("https://zeitung.dev/abo");

    texts.next();

    ReadLaterItem item = items.findById(itemId).orElseThrow();
    assertThat(item.getTextStatus()).isEqualTo(TextStatus.PARTIAL);
    assertThat(item.getTextNote()).isEqualTo("Bezahlschranke nach dem Vorspann");
    assertThat(item.getReadingMinutes()).isEqualTo(1);
  }

  @Test
  void givesUpAfterThreeFailures() {
    container.answer(EXTRACT, 502, JSON, "{\"error\":\"kaputt\"}");
    long itemId = save("https://blog.dev/kaputt");

    texts.next();
    texts.next();
    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isNull();
    texts.next();

    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isEqualTo(TextStatus.FAILED);
    assertThat(texts.next()).isFalse();
  }

  @Test
  void waitsWhileClaudeIsNotLoggedIn() {
    container.answer(EXTRACT, 503, JSON, "{\"error\":\"claude: Not logged in\"}");
    long itemId = save("https://blog.dev/spaeter");

    for (int i = 0; i < 5; i++) {
      assertThat(texts.next()).isFalse();
    }

    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isNull();
  }

  @Test
  void skipsVideosWithoutAskingTheContainer() {
    long itemId = save("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    int before = container.received().size();

    texts.next();

    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isEqualTo(TextStatus.SKIPPED);
    assertThat(container.received()).hasSize(before);
  }

  @Test
  void readingTimeRoundsToWholeMinutes() {
    assertThat(ArticleTexts.minutes(null)).isNull();
    assertThat(ArticleTexts.minutes("kurz")).isEqualTo(1);
    assertThat(ArticleTexts.minutes("a ".repeat(2900))).isEqualTo(15);
  }
}
