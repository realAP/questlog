package de.realap.questlog.readlater;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Adapter zum KI-Container (Prototyp, #86): Claude Code lädt die Seite selbst, wählt die Absätze
 * des Artikels aus, und der Container setzt den Text wörtlich aus der Seite zusammen. Übersetzen
 * (#91) und Zusammenfassen gehen über denselben Container.
 */
@Component
class ClaudeContainer implements ArticleSource, Translator, TextCleaner, Summarizer, ChatPartner {

  private static final Duration CONNECT = Duration.ofSeconds(5);

  /** Dieselbe Meldung für jeden Endpunkt: Der Container ist aus oder antwortet nicht. */
  private static final String OFFLINE = "KI-Container nicht erreichbar";

  /** Feldname für den Text in jeder Anfrage an den Container. */
  private static final String TEXT = "text";

  private final RestClient client;

  ClaudeContainer(KiProperties properties) {
    var factory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT).build());
    factory.setReadTimeout(properties.timeout());
    this.client =
        RestClient.builder()
            .baseUrl(properties.enabled() ? properties.url() : "http://localhost")
            .requestFactory(factory)
            .build();
  }

  /**
   * Antwort des Containers.
   *
   * @param status ok, partial oder failed
   * @param text der Text
   * @param language Sprache
   * @param note Hinweis
   */
  record Answer(String status, String text, String language, String note, Double cost) {}

  /**
   * Übersetzung vom Container.
   *
   * @param text der deutsche Text
   */
  record Translation(String text, Double cost) {}

  /**
   * Kurzfassung vom Container.
   *
   * @param text die Zusammenfassung
   * @param cost was der Durchlauf gekostet hat
   */
  record Shortened(String text, String version, Double cost) {}

  /** Was der Container auf eine Frage antwortet. */
  record Replied(String text, Double cost) {}

  /**
   * Geputzter Rohtext.
   *
   * @param text der Artikel ohne Beiwerk
   * @param language Sprache
   * @param note Hinweis, falls nichts Brauchbares drin war
   */
  record Cleaned(String text, String language, String note, Double cost) {}

  /** Ein älterer Container meldet noch keine Kosten; dann zählt der Durchlauf als kostenlos. */
  private static double dollars(Double reported) {
    return reported == null ? 0 : reported;
  }

  @Override
  public Article clean(String raw) {
    Cleaned answer;
    try {
      answer = client.post().uri("/clean").body(Map.of(TEXT, raw)).retrieve().body(Cleaned.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      throw new Unavailable(OFFLINE, e);
    } catch (RestClientException e) {
      return Article.free(TextStatus.FAILED, "", null, "Putzen fehlgeschlagen");
    }
    String text = answer == null || answer.text() == null ? "" : answer.text().strip();
    if (text.isEmpty()) {
      return new Article(
          TextStatus.FAILED,
          "",
          null,
          answer == null ? "Leere Antwort" : answer.note(),
          dollars(answer == null ? null : answer.cost()));
    }
    return new Article(
        TextStatus.COMPLETE, text, answer.language(), answer.note(), dollars(answer.cost()));
  }

  @Override
  public Translated translate(String text) {
    Translation answer;
    try {
      answer =
          client
              .post()
              .uri("/translate")
              .body(Map.of(TEXT, text))
              .retrieve()
              .body(Translation.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      throw new Unavailable(OFFLINE, e);
    } catch (RestClientException e) {
      throw new Translator.Failed("Übersetzen fehlgeschlagen", e);
    }
    if (answer == null || answer.text() == null || answer.text().isBlank()) {
      throw new Translator.Failed("Leere Übersetzung", null);
    }
    return new Translated(answer.text().strip(), dollars(answer.cost()));
  }

  @Override
  public Summary summarize(String text, String prompt) {
    Shortened answer;
    Map<String, String> body = body(text, prompt);
    try {
      answer = client.post().uri("/summarize").body(body).retrieve().body(Shortened.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      throw new Unavailable(OFFLINE, e);
    } catch (RestClientException e) {
      throw new Summarizer.Failed("Zusammenfassen fehlgeschlagen", e);
    }
    if (answer == null || answer.text() == null || answer.text().isBlank()) {
      throw new Summarizer.Failed("Leere Zusammenfassung", null);
    }
    return new Summary(answer.text().strip(), answer.version(), dollars(answer.cost()));
  }

  /** Der Rumpf fürs Zusammenfassen: ohne eigene Anweisung nimmt der Container seine eigene. */
  private static Map<String, String> body(String text, String prompt) {
    return prompt == null || prompt.isBlank()
        ? Map.of(TEXT, text)
        : Map.of(TEXT, text, "prompt", prompt);
  }

  @Override
  public ChatPartner.Answer answer(String context, List<ChatPartner.Turn> conversation) {
    Replied answer;
    try {
      answer =
          client
              .post()
              .uri("/chat")
              .body(Map.of("context", context, "messages", conversation))
              .retrieve()
              .body(Replied.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      throw new Unavailable(OFFLINE, e);
    } catch (RestClientException e) {
      throw new ChatPartner.Failed("Keine Antwort", e);
    }
    if (answer == null || answer.text() == null || answer.text().isBlank()) {
      throw new ChatPartner.Failed("Leere Antwort", null);
    }
    return new ChatPartner.Answer(answer.text().strip(), dollars(answer.cost()));
  }

  /** Wonach der Container gerade sucht. */
  record Live(String query) {}

  @Override
  public String searching() {
    try {
      Live live = client.get().uri("/chat/live").retrieve().body(Live.class);
      return live == null || live.query() == null || live.query().isBlank() ? null : live.query();
    } catch (RestClientException e) {
      // Nur Beiwerk: Wenn der Container schweigt, steht im Gespräch eben weiter „denkt nach“.
      return null;
    }
  }

  /** Die Prompt-Fassung des Containers, zum Anzeigen. */
  record Standard(String prompt, String version) {}

  @Override
  public String defaultPrompt() {
    try {
      Standard answer = client.get().uri("/summarize/prompt").retrieve().body(Standard.class);
      return answer == null || answer.prompt() == null ? "" : answer.prompt();
    } catch (RestClientException e) {
      throw new Unavailable(OFFLINE, e);
    }
  }

  @Override
  public Article extract(String url) {
    Answer answer;
    try {
      answer = client.post().uri("/extract").body(Map.of("url", url)).retrieve().body(Answer.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      // Container aus, Claude nicht angemeldet oder am Limit: liegt nicht am Artikel.
      throw new Unavailable(OFFLINE, e);
    } catch (RestClientException e) {
      return Article.free(TextStatus.FAILED, "", null, "Auftrag fehlgeschlagen");
    }
    if (answer == null) {
      return Article.free(TextStatus.FAILED, "", null, "Leere Antwort");
    }
    TextStatus status = TextStatus.fromContainer(answer.status());
    String text = answer.text() == null ? "" : answer.text().strip();
    if (text.isEmpty() && status != TextStatus.FAILED) {
      status = TextStatus.FAILED;
    }
    return new Article(status, text, answer.language(), answer.note(), dollars(answer.cost()));
  }
}
