package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

/**
 * Artikeltext, Lesezeit und Kurzfassung über den KI-Container, hier ein Stub; Text auch von Hand
 * eingefügt.
 */
// Ein Aufbau, viele Fälle: Trennen würde nur denselben Stub noch einmal hochziehen.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class ArticleTextsTest {

  private static final String JSON = "application/json";
  private static final String EXTRACT = "/extract";
  private static final String CLEAN = "/clean";
  private static final String SUMMARIZE = "/summarize";
  private static final String CHAT = "/chat";
  private static final String BROKEN = "{\"error\":\"kaputt\"}";
  private static final String ABO = "https://zeitung.dev/abo";
  private static final String RAW = "Menü Start\nErster Absatz.\n\nWerbung\nZweiter Absatz.";
  private static StubServer container;

  @Autowired private ArticleTexts texts;
  @Autowired private Summaries summaries;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private ReadLaterTestData data;
  @Autowired private Prompts prompts;
  @Autowired private Chats chats;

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
    prompts.reset();
  }

  /** Wartet, bis die Antwort aus dem Hintergrund da ist – oder feststeht, dass keine kommt. */
  @SuppressWarnings("PMD.DoNotUseThreads") // Der Hintergrund braucht Zeit; abwarten ist der Test.
  private List<ChatMessage> settled(long itemId) throws InterruptedException {
    for (int tries = 0; tries < 100; tries++) {
      List<ChatMessage> talk = chats.history(itemId);
      if (talk.size() == 2 && !talk.get(1).isWaiting()) {
        return talk;
      }
      Thread.sleep(50);
    }
    throw new AssertionError("Die Antwort blieb aus");
  }

  private long save(String url) {
    return links.save(url, "Titel", List.of()).item().getId();
  }

  @Test
  void theQuestionGoesToTheContainerWithArticleAndHistory() throws InterruptedException {
    container.answer(CHAT, 200, JSON, "{\"text\":\"Darum geht es.\",\"cost\":0.01}");
    long itemId = save("https://blog.dev/reden");
    ReadLaterItem item = items.findById(itemId).orElseThrow();
    item.storeText(TextStatus.COMPLETE, "Postgres kann Warteschlangen.", "de", null, 3);
    items.save(item);

    chats.answerLater(itemId, chats.ask(itemId, "Lohnt sich das?"));

    List<ChatMessage> talk = settled(itemId);
    assertThat(talk.get(0).getText()).isEqualTo("Lohnt sich das?");
    assertThat(talk.get(1).getText()).isEqualTo("Darum geht es.");
    assertThat(container.bodies().getLast())
        .contains("Postgres kann Warteschlangen.")
        .contains("Lohnt sich das?");
    assertThat(items.findById(itemId).orElseThrow().getKiCostMicros()).isEqualTo(10_000);
  }

  @Test
  void anAnswerThatNeverComesLeavesTheQuestionStanding() throws InterruptedException {
    container.answer(CHAT, 502, JSON, BROKEN);
    long itemId = save("https://blog.dev/stumm");

    chats.answerLater(itemId, chats.ask(itemId, "Und nun?"));

    List<ChatMessage> talk = settled(itemId);
    assertThat(talk.get(0).getText()).isEqualTo("Und nun?");
    assertThat(talk.get(1).isFailed()).isTrue();

    chats.clear(itemId);
    assertThat(chats.history(itemId)).isEmpty();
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
    container.answer(EXTRACT, 502, JSON, BROKEN);
    long itemId = save("https://blog.dev/kaputt");

    texts.next();
    texts.next();
    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isNull();
    texts.next();

    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isEqualTo(TextStatus.FAILED);
    assertThat(texts.next()).isFalse();
  }

  @Test
  void warnsWhenTheContainerStaysDown() {
    container.answer(EXTRACT, 503, JSON, "{\"error\":\"claude: Not logged in\"}");
    save("https://blog.dev/stumm");
    try (LogSpy log = LogSpy.watching(ArticleTexts.class)) {
      for (int i = 0; i < ArticleTexts.QUIET_TRIES; i++) {
        texts.next();
      }
      assertThat(log.warnings()).anyMatch(line -> line.contains("Durchläufen nicht erreichbar"));

      container.answer(EXTRACT, 200, JSON, "{\"status\":\"ok\",\"text\":\"Da.\"}");
      texts.next();
      assertThat(log.lines()).anyMatch(line -> line.contains("antwortet wieder"));
    }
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

  /** Der Knopf „Nochmal versuchen“: aufgegeben heißt nicht endgültig. */
  @Test
  void retryingFetchesTheTextAgain() {
    container.answer(EXTRACT, 502, JSON, BROKEN);
    long itemId = save("https://blog.dev/nochmal");
    for (int i = 0; i < 3; i++) {
      texts.next();
    }
    assertThat(items.findById(itemId).orElseThrow().getTextStatus()).isEqualTo(TextStatus.FAILED);

    texts.retry(itemId);
    container.answer(
        EXTRACT, 200, JSON, "{\"status\":\"ok\",\"text\":\"Jetzt da.\",\"language\":\"de\"}");

    assertThat(texts.next()).isTrue();
    assertThat(items.findById(itemId).orElseThrow().getArticleText()).isEqualTo("Jetzt da.");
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

  @Test
  void cleansPastedTextAndCountsTheReadingTime() {
    String words = "Wort ".repeat(1000).strip();
    container.answer(
        CLEAN, 200, JSON, "{\"text\":\"" + words + "\",\"language\":\"de\",\"note\":null}");
    long itemId = save(ABO);
    texts.paste(itemId, RAW);

    assertThat(items.findById(itemId).orElseThrow().getPastedText()).isEqualTo(RAW);
    assertThat(texts.next()).isTrue();

    ReadLaterItem item = items.findById(itemId).orElseThrow();
    assertThat(item.getPastedText()).isNull();
    assertThat(item.getTextStatus()).isEqualTo(TextStatus.COMPLETE);
    assertThat(item.getArticleText()).isEqualTo(words);
    assertThat(item.getLanguage()).isEqualTo("de");
    assertThat(item.getReadingMinutes()).isEqualTo(5);
  }

  @Test
  void pastedTextGoesBeforeFetching() {
    container.answer(CLEAN, 200, JSON, "{\"text\":\"Der Artikel.\",\"language\":\"de\"}");
    save("https://blog.dev/zuerst-gespeichert");
    long pasted = save(ABO);
    texts.paste(pasted, RAW);
    int before = container.received().size();

    texts.next();

    assertThat(items.findById(pasted).orElseThrow().getArticleText()).isEqualTo("Der Artikel.");
    assertThat(container.received().subList(before, container.received().size()))
        .containsOnly(CLEAN);
  }

  @Test
  void pastingAgainReplacesWhatWasThereBefore() {
    container.answer(CLEAN, 200, JSON, "{\"text\":\"Neuer Text.\",\"language\":\"de\"}");
    long itemId = save(ABO);
    texts.paste(itemId, "Alter Kram");
    texts.next();
    texts.paste(itemId, RAW);
    texts.next();

    assertThat(items.findById(itemId).orElseThrow().getArticleText()).isEqualTo("Neuer Text.");
  }

  @Test
  void withoutAnArticleInTheRawTextTheNoteStays() {
    container.answer(CLEAN, 200, JSON, "{\"text\":\"\",\"note\":\"Kein Artikel gefunden\"}");
    long itemId = save(ABO);
    texts.paste(itemId, "Nur Navigation");

    texts.next();

    ReadLaterItem item = items.findById(itemId).orElseThrow();
    assertThat(item.getPastedText()).isNull();
    assertThat(item.getTextStatus()).isEqualTo(TextStatus.FAILED);
    assertThat(item.getTextNote()).isEqualTo("Kein Artikel gefunden");
  }

  @Test
  void keepsTheRawTextWhileTheContainerIsDown() {
    container.answer(CLEAN, 503, JSON, "{\"error\":\"claude: Not logged in\"}");
    long itemId = save(ABO);
    texts.paste(itemId, RAW);

    assertThat(texts.next()).isFalse();

    assertThat(items.findById(itemId).orElseThrow().getPastedText()).isEqualTo(RAW);
  }

  @Test
  void emptyPasteIsRefused() {
    long itemId = save(ABO);

    assertThatThrownBy(() -> texts.paste(itemId, "   "))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void writesTheSummaryOnceTheTextIsThere() {
    container.answer(
        EXTRACT, 200, JSON, "{\"status\":\"ok\",\"text\":\"Queues in der Datenbank.\"}");
    container.answer(
        SUMMARIZE,
        200,
        JSON,
        "{\"text\":\"Eine eigene Queue kostet mehr, als sie bringt.\",\"cost\":0.004}");
    long itemId = save("https://blog.dev/queue");
    texts.next();

    assertThat(summaries.next()).isTrue();

    ReadLaterItem item = items.findById(itemId).orElseThrow();
    assertThat(item.getSummary()).isEqualTo("Eine eigene Queue kostet mehr, als sie bringt.");
    assertThat(item.getKiCostMicros()).isEqualTo(4000);
    // Ein zweites Mal gibt es nichts zu tun: Dieselbe Kurzfassung wird nicht noch einmal bezahlt.
    assertThat(summaries.next()).isFalse();
  }

  @Test
  void theOwnPromptGoesToTheContainer() {
    container.answer(
        EXTRACT, 200, JSON, "{\"status\":\"ok\",\"text\":\"Queues in der Datenbank.\"}");
    container.answer(
        SUMMARIZE, 200, JSON, "{\"text\":\"Kurz.\",\"version\":\"4711abcd\",\"cost\":0.001}");
    prompts.save("Fass kurz zusammen:\n{{TEXT}}");

    long itemId = save("https://blog.dev/prompt");
    texts.next();
    assertThat(summaries.next()).isTrue();
    ReadLaterItem item = items.findById(itemId).orElseThrow();

    assertThat(container.bodies()).anyMatch(body -> body.contains("Fass kurz zusammen"));
    // Die Kennung kommt vom Container und sagt, welche Fassung die Kurzfassung geschrieben hat.
    assertThat(item.getSummaryVersion()).isEqualTo("4711abcd");
  }

  @Test
  void stopsSummarizingAfterTooManyFailures() {
    container.answer(EXTRACT, 200, JSON, "{\"status\":\"ok\",\"text\":\"Irgendein Text.\"}");
    container.answer(SUMMARIZE, 500, JSON, BROKEN);
    long itemId = save("https://blog.dev/kaputt");
    texts.next();

    for (int round = 0; round < 5; round++) {
      summaries.next();
    }

    assertThat(items.findById(itemId).orElseThrow().getSummary()).isNull();
    assertThat(summaries.next()).isFalse();
  }
}
