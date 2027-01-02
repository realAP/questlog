package de.realap.questlog.speech;

import static de.realap.questlog.speech.MossStub.hangUp;
import static de.realap.questlog.speech.MossStub.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/** Der TTS-Client gegen einen Stub, der sich so unzuverlässig benimmt wie das echte MOSS-CDN. */
// Jeder Weg durch die API braucht seinen eigenen Test, beide Anbieter auch.
@SuppressWarnings("PMD.TooManyMethods")
class MossClientTest {

  private static final String BASE = "/v1";
  private static final String SPEECH = "/v1/audio/speech";
  private static final String TASK = "/v1/audio/tasks/t1";
  private static final String TEXT = "Text";

  @TempDir Path dir;
  private MossStub stub;
  private MossClient client;

  static SpeechProperties properties(URI base, Path audio) {
    return properties("moss", base, audio, "stimme");
  }

  static SpeechProperties properties(String provider, URI base, Path audio, String voice) {
    return new SpeechProperties(
        provider,
        "geheim",
        base,
        "moss-tts-2.0-pro-preview",
        voice,
        audio,
        "64k",
        new java.math.BigDecimal("0.024"),
        8000,
        Duration.ofMillis(500),
        Duration.ofSeconds(5),
        Duration.ofMillis(300),
        3,
        3,
        4,
        Duration.ofMillis(1));
  }

  @BeforeEach
  void start() throws IOException {
    stub = MossStub.start();
    client =
        new MossClient(properties(URI.create(stub.url(BASE)), dir), JsonMapper.builder().build());
  }

  @AfterEach
  void stop() {
    stub.close();
  }

  @Test
  void submitsAsynchronouslyWithKeyAndLanguage() throws InterruptedException {
    stub.answer(SPEECH, json(200, "{\"id\":\"t1\",\"status\":\"PENDING\",\"retry_after\":3}"));

    MossClient.Task task = client.submit("Hallo Welt", Language.GERMAN);

    assertThat(task.number()).isEqualTo("t1");
    assertThat(task.retryAfter()).isEqualTo(3);
    MossStub.Seen sent = stub.requests().getFirst();
    assertThat(sent.auth()).isEqualTo("Bearer geheim");
    assertThat(sent.body())
        .contains("\"input\":\"Hallo Welt\"")
        .contains("\"async\":true")
        .contains("\"delivery_method\":\"url\"")
        .contains("\"language\":\"German\"");
  }

  @Test
  void speaksOpenRoutersDialect() throws InterruptedException {
    var openrouter =
        new MossClient(
            properties("openrouter", URI.create(stub.url(BASE)), dir, ""),
            JsonMapper.builder().build());
    stub.answer("/v1/audio/speech/jobs", json(202, "{\"id\":\"j1\",\"status\":\"pending\"}"));
    stub.answer(
        "/v1/audio/speech/jobs/j1",
        json(
            200,
            "{\"status\":\"completed\",\"url\":\"https://cdn.example/a.mp3\","
                + "\"usage\":{\"input_characters\":42}}"));

    MossClient.Task sent = openrouter.submit("Hallo Welt", Language.GERMAN);
    MossClient.Task done = openrouter.task("j1");

    assertThat(sent.number()).isEqualTo("j1");
    // Ohne Stimme bleibt das Feld weg, sonst lehnt OpenRouter das Modell ab.
    assertThat(stub.requests().getFirst().body())
        .contains("\"model\":\"moss-tts-2.0-pro-preview\"")
        .contains("\"response_format\":\"mp3\"")
        .doesNotContain("voice")
        .doesNotContain("async");
    assertThat(done.succeeded()).isTrue();
    assertThat(done.failed()).isFalse();
    assertThat(done.url()).isEqualTo("https://cdn.example/a.mp3");
    assertThat(done.billedCharacters()).isEqualTo(42);
  }

  @Test
  void namesTheVoiceForOpenRouterWhenThereIsOne() throws InterruptedException {
    var openrouter =
        new MossClient(
            properties("openrouter", URI.create(stub.url(BASE)), dir, "voice_481"),
            JsonMapper.builder().build());
    stub.answer("/v1/audio/speech/jobs", json(202, "{\"id\":\"j2\"}"));

    openrouter.submit(TEXT, Language.GERMAN);

    assertThat(stub.requests().getFirst().body()).contains("\"voice\":\"voice_481\"");
  }

  @Test
  void neverResendsWhenTheConnectionBreaksAfterSending() {
    stub.answer(SPEECH, hangUp());

    assertThatThrownBy(() -> client.submit(TEXT, Language.GERMAN))
        .isInstanceOfSatisfying(
            MossException.class,
            e -> assertThat(e.getKind()).isEqualTo(MossException.Kind.MAYBE_BILLED));
    assertThat(stub.posts()).isEqualTo(1);
  }

  @Test
  void retriesOnlyWhileNoConnectionComesUp() throws IOException {
    String closed;
    try (MossStub gone = MossStub.start()) {
      closed = gone.url(BASE);
    }
    var nowhere = new MossClient(properties(URI.create(closed), dir), JsonMapper.builder().build());

    assertThatThrownBy(() -> nowhere.submit(TEXT, Language.GERMAN))
        .isInstanceOfSatisfying(
            MossException.class, e -> assertThat(e.getKind()).isEqualTo(MossException.Kind.RETRY));
  }

  @Test
  void serverErrorsOnSubmitCountAsMaybeBilled() {
    stub.answer(SPEECH, json(524, "<html>timeout</html>"));

    assertThatThrownBy(() -> client.submit(TEXT, Language.GERMAN))
        .isInstanceOfSatisfying(
            MossException.class,
            e -> assertThat(e.getKind()).isEqualTo(MossException.Kind.MAYBE_BILLED));
  }

  @Test
  void rejectionsCarryTheTraceIdForSupport() {
    stub.answer(
        SPEECH,
        json(
            401,
            "{\"error\":{\"code\":\"invalid_api_key\",\"message\":\"nope\"},"
                + "\"trace_id\":\"tr-9\"}"));

    assertThatThrownBy(() -> client.submit(TEXT, Language.GERMAN))
        .isInstanceOfSatisfying(
            MossException.class,
            e -> {
              assertThat(e.getKind()).isEqualTo(MossException.Kind.FAILED);
              assertThat(e.getMessage()).contains("invalid_api_key").contains("tr-9");
            });
  }

  @Test
  void readsFinishedTask() throws InterruptedException {
    stub.answer(
        TASK,
        json(
            200,
            "{\"usage\":{\"input_characters\":13812},\"id\":\"t1\",\"status\":\"SUCCESS\","
                + "\"url\":\"https://img.example/a.wav\"}"));

    MossClient.Task task = client.task("t1");

    assertThat(task.succeeded()).isTrue();
    assertThat(task.url()).isEqualTo("https://img.example/a.wav");
    assertThat(task.billedCharacters()).isEqualTo(13_812);
  }

  @Test
  void pollingErrorsAreRetriedButMissingTaskIsNot() {
    stub.answer(TASK, json(503, "busy"));
    assertThatThrownBy(() -> client.task("t1"))
        .isInstanceOfSatisfying(
            MossException.class, e -> assertThat(e.getKind()).isEqualTo(MossException.Kind.RETRY));

    stub.answer("/v1/audio/tasks/weg", json(404, "{}"));
    assertThatThrownBy(() -> client.task("weg"))
        .isInstanceOfSatisfying(
            MossException.class, e -> assertThat(e.getKind()).isEqualTo(MossException.Kind.FAILED));
  }
}
