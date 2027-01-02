package de.realap.questlog.speech;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLHandshakeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Spricht mit der TTS-API: Auftrag abschicken und Stand abfragen. Das Laden der fertigen Datei
 * macht {@link AudioDownload}.
 *
 * <p>Zwei Anbieter, fast dieselbe API (siehe {@code tts-scripts/openrouter-tts.sh}). Es
 * unterscheiden sich nur die Pfade, der Name des Stimmen-Feldes und die Wörter für „fertig“ und
 * „gescheitert“. OpenRouter hält ein fertiges Audio 24 Stunden bereit, MOSS nur kurz.
 *
 * <p>Die API liegt hinter einem Alibaba-CDN, das jede zweite bis zehnte Verbindung hängen lässt
 * oder abbricht. Deshalb gilt (gemessen mit {@code tts-scripts/moss-tts.sh}, Dezember 2026):
 *
 * <ul>
 *   <li>Immer asynchron. Synchron dauert ein langer Text über 100 s, das CDN antwortet mit 524, und
 *       der Auftrag ist trotzdem bezahlt, ohne dass man an das Ergebnis kommt.
 *   <li>Ein Auftrag wird nur dann erneut geschickt, wenn die Verbindung nie zustande kam. Bei jedem
 *       anderen Fehler könnte er angekommen und bezahlt sein.
 *   <li>Abfragen kosten nichts und dürfen beliebig oft wiederholt werden.
 * </ul>
 *
 * <p>Ins Log kommen weder der Schlüssel noch der Text, nur Auftragsnummern und Fehlercodes.
 */
@Component
class MossClient {

  private static final Logger LOG = LoggerFactory.getLogger(MossClient.class);
  private static final int REASON_MAX = 300;
  private static final int STATUS_OK = 200;
  private static final int SUCCESS_END = 300;
  private static final int NOT_FOUND = 404;
  private static final int TOO_MANY = 429;
  private static final int CLIENT_ERROR = 400;
  private static final int SERVER_ERROR = 500;

  private final SpeechProperties properties;
  private final JsonMapper json;
  private final HttpClient client;

  MossClient(SpeechProperties properties, JsonMapper json) {
    this.properties = properties;
    this.json = json;
    this.client = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
  }

  /**
   * Stand eines Auftrags, wie MOSS ihn meldet.
   *
   * @param mainNumber Auftragsnummer ({@code id})
   * @param altNumber dieselbe Nummer als {@code task_id}
   * @param status bei MOSS PENDING, PROCESSING, SUCCESS oder FAILED; bei OpenRouter pending,
   *     processing, completed oder failed
   * @param url Download-Adresse, sobald fertig; nur kurz gültig
   * @param usage abgerechnete Menge
   * @param retryAfter Sekunden bis zur nächsten sinnvollen Abfrage
   * @param body die rohe Antwort; bei FAILED steht die Begründung nur dort
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record Task(
      @JsonProperty("id") String mainNumber,
      @JsonProperty("task_id") String altNumber,
      String status,
      String url,
      Usage usage,
      @JsonProperty("retry_after") Integer retryAfter,
      @JsonIgnore String body) {

    String number() {
      return mainNumber != null ? mainNumber : altNumber;
    }

    boolean succeeded() {
      // MOSS schreibt SUCCESS, OpenRouter completed.
      return "SUCCESS".equals(status)
          || "completed".equals(status)
          || status == null && url != null;
    }

    boolean failed() {
      return "FAILED".equals(status) || "failed".equals(status);
    }

    /**
     * Was MOSS zu einem gescheiterten Auftrag sagt. Welches Feld die Begründung trägt, ist nicht
     * dokumentiert, darum steht hier die ganze Antwort, gekürzt.
     */
    String reason() {
      if (body == null || body.isBlank()) {
        return "Der Anbieter meldet FAILED, ohne Begründung";
      }
      String kurz = body.strip().replaceAll("\\s+", " ");
      return kurz.length() <= REASON_MAX ? kurz : kurz.substring(0, REASON_MAX) + " …";
    }

    Task withBody(String raw) {
      return new Task(mainNumber, altNumber, status, url, usage, retryAfter, raw);
    }

    Integer billedCharacters() {
      return usage == null ? null : usage.inputCharacters();
    }
  }

  /**
   * Abgerechnete Menge.
   *
   * @param inputCharacters Zeichen, nach denen MOSS abrechnet
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record Usage(@JsonProperty("input_characters") Integer inputCharacters) {}

  /**
   * Fehler, wie MOSS ihn meldet.
   *
   * @param error was schiefging
   * @param traceId braucht der MOSS-Support
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record ErrorBody(Problem error, @JsonProperty("trace_id") String traceId) {}

  /**
   * Inhalt eines Fehlers.
   *
   * @param code Fehlercode
   * @param message Beschreibung
   */
  @JsonIgnoreProperties(ignoreUnknown = true)
  record Problem(String code, String message) {}

  /**
   * Schickt einen Auftrag ab. Kommt die Verbindung nicht zustande, wird es bis zu {@code
   * sendAttempts} mal versucht; sonst nie zweimal.
   *
   * @return die Antwort mit Auftragsnummer
   */
  Task submit(String text, Language language) throws InterruptedException {
    HttpRequest request =
        api(properties.openrouter() ? "/audio/speech/jobs" : "/audio/speech")
            .header("Content-Type", "application/json")
            .POST(
                HttpRequest.BodyPublishers.ofByteArray(
                    json.writeValueAsBytes(payload(text, language))))
            .build();
    for (int attempt = 1; ; attempt++) {
      try {
        return accepted(client.send(request, HttpResponse.BodyHandlers.ofByteArray()));
      } catch (ConnectException | HttpConnectTimeoutException | SSLHandshakeException e) {
        if (attempt >= properties.sendAttempts()) {
          throw new MossException(MossException.Kind.RETRY, "Keine Verbindung zur TTS-API", e);
        }
        LOG.info("Keine Verbindung zur TTS-API, Auftrag nicht gesendet");
        TimeUnit.MILLISECONDS.sleep(properties.pause().toMillis() * attempt);
      } catch (IOException e) {
        throw new MossException(
            MossException.Kind.MAYBE_BILLED,
            "Verbindung abgebrochen (" + e.getClass().getSimpleName() + ")",
            e);
      }
    }
  }

  /** Der Auftrag selbst. OpenRouter kennt kein async-Feld, dort ist dieser Pfad immer asynchron. */
  private Map<String, Object> payload(String text, Language language) {
    if (properties.openrouter()) {
      return properties.voiceId().isBlank()
          ? Map.of("model", properties.model(), "input", text, "response_format", "mp3")
          : Map.of(
              "model",
              properties.model(),
              "input",
              text,
              "response_format",
              "mp3",
              "voice",
              properties.voiceId());
    }
    return Map.of(
        "model",
        properties.model(),
        "input",
        text,
        "voice_id",
        properties.voiceId(),
        "response_format",
        "mp3",
        "delivery_method",
        "url",
        "async",
        true,
        "language",
        language.mossName());
  }

  private Task accepted(HttpResponse<byte[]> response) {
    int status = response.statusCode();
    if (status < STATUS_OK || status >= SUCCESS_END) {
      throw apiError(
          response,
          status >= SERVER_ERROR ? MossException.Kind.MAYBE_BILLED : MossException.Kind.FAILED);
    }
    Task task = read(response.body());
    if (task.number() == null && task.url() == null) {
      throw new MossException(MossException.Kind.MAYBE_BILLED, "Antwort ohne Auftragsnummer");
    }
    return task;
  }

  /** Fragt den Stand eines Auftrags ab. Kostet nichts, darf also wiederholt werden. */
  Task task(String taskNumber) throws InterruptedException {
    HttpResponse<byte[]> response;
    try {
      response =
          client.send(
              api(properties.openrouter()
                      ? "/audio/speech/jobs/" + taskNumber
                      : "/audio/tasks/" + taskNumber)
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofByteArray());
    } catch (IOException e) {
      throw new MossException(
          MossException.Kind.RETRY, "Abfrage fehlgeschlagen: " + e.getClass().getSimpleName(), e);
    }
    int status = response.statusCode();
    if (status == STATUS_OK) {
      return read(response.body());
    }
    boolean temporary = status >= SERVER_ERROR || status == TOO_MANY || status < CLIENT_ERROR;
    throw apiError(
        response,
        temporary && status != NOT_FOUND ? MossException.Kind.RETRY : MossException.Kind.FAILED);
  }

  private HttpRequest.Builder api(String path) {
    return HttpRequest.newBuilder(URI.create(properties.apiBase() + path))
        .timeout(properties.requestTimeout())
        .header("Authorization", "Bearer " + properties.apiKey())
        .header("Accept", "application/json");
  }

  private Task read(byte[] body) {
    try {
      return json.readValue(body, Task.class).withBody(new String(body, StandardCharsets.UTF_8));
    } catch (JacksonException e) {
      throw new MossException(MossException.Kind.RETRY, "Antwort nicht lesbar", e);
    }
  }

  private MossException apiError(HttpResponse<byte[]> response, MossException.Kind kind) {
    StringBuilder detail = new StringBuilder(128).append("HTTP ").append(response.statusCode());
    try {
      ErrorBody body = json.readValue(response.body(), ErrorBody.class);
      if (body.error() != null) {
        detail.append(' ').append(body.error().code()).append(": ").append(body.error().message());
      }
      if (body.traceId() != null) {
        detail.append(" (trace_id ").append(body.traceId()).append(')');
      }
    } catch (JacksonException e) {
      detail.append(" (Antwort ohne JSON)");
    }
    return new MossException(kind, detail.toString());
  }
}
