package de.realap.questlog.readlater;

import java.net.http.HttpClient;
import java.time.Duration;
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
 * (#91) geht über denselben Container.
 */
@Component
class ClaudeContainer implements ArticleSource, Translator, TextCleaner {

  private static final Duration CONNECT = Duration.ofSeconds(5);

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
      answer = client.post().uri("/clean").body(Map.of("text", raw)).retrieve().body(Cleaned.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      throw new Unavailable("KI-Container nicht erreichbar", e);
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
              .body(Map.of("text", text))
              .retrieve()
              .body(Translation.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      throw new Unavailable("KI-Container nicht erreichbar", e);
    } catch (RestClientException e) {
      throw new Failed("Übersetzen fehlgeschlagen", e);
    }
    if (answer == null || answer.text() == null || answer.text().isBlank()) {
      throw new Failed("Leere Übersetzung", null);
    }
    return new Translated(answer.text().strip(), dollars(answer.cost()));
  }

  @Override
  public Article extract(String url) {
    Answer answer;
    try {
      answer = client.post().uri("/extract").body(Map.of("url", url)).retrieve().body(Answer.class);
    } catch (ResourceAccessException | HttpServerErrorException.ServiceUnavailable e) {
      // Container aus, Claude nicht angemeldet oder am Limit: liegt nicht am Artikel.
      throw new Unavailable("KI-Container nicht erreichbar", e);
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
