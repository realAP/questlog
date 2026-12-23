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

/** Der MOSS-Client gegen einen Stub, der sich so unzuverlässig benimmt wie das echte CDN. */
class MossClientTest {

  private static final String SPEECH = "/v1/audio/speech";
  private static final String TASK = "/v1/audio/tasks/t1";
  private static final String TEXT = "Text";

  @TempDir Path dir;
  private MossStub stub;
  private MossClient client;

  static SpeechProperties properties(URI base, Path audio) {
    return new SpeechProperties(
        "geheim",
        base,
        "moss-tts-2.0-pro-preview",
        "stimme",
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
        new MossClient(properties(URI.create(stub.url("/v1")), dir), JsonMapper.builder().build());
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
      closed = gone.url("/v1");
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
