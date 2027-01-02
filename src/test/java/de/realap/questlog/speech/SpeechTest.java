package de.realap.questlog.speech;

import static de.realap.questlog.speech.MossStub.file;
import static de.realap.questlog.speech.MossStub.hangUp;
import static de.realap.questlog.speech.MossStub.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.realap.questlog.PostgresContainerConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Aufträge von der Abgabe bis zur fertigen Datei, gegen einen MOSS-Stub und echte PostgreSQL. */
@SpringBootTest
@Import(PostgresContainerConfig.class)
// Jeder Test schreibt seine Stub-Antwort selbst, und jeder Weg durch MOSS braucht seinen eigenen.
@SuppressWarnings({"PMD.AvoidDuplicateLiterals", "PMD.TooManyMethods"})
class SpeechTest {

  private static final byte[] MP3 = {'I', 'D', '3', 4, 0, 0, 0, 0, 0, 0, 1, 2, 3};
  private static MossStub stub;

  @Autowired private Speech speech;
  @Autowired private SpeechWorker worker;
  @Autowired private SpeechJobRepository jobs;

  @DynamicPropertySource
  static void moss(DynamicPropertyRegistry registry) throws IOException {
    stub = MossStub.start();
    Path audio = Files.createTempDirectory("audio");
    // Die Wege durch MOSS sind hier gemeint; OpenRouter prüft MossClientTest.
    registry.add("questlog.speech.provider", () -> "moss");
    registry.add("questlog.speech.voice-id", () -> "stimme");
    registry.add("questlog.speech.price-per10k", () -> "0.024");
    registry.add("questlog.speech.api-key", () -> "test");
    registry.add("questlog.speech.api-base", () -> stub.url("/v1"));
    registry.add("questlog.speech.audio-dir", audio::toString);
    registry.add("questlog.speech.tick", () -> "PT1H");
    registry.add("questlog.speech.pause", () -> "1ms");
    // Klein, damit ein kurzer Text im Test schon gestückelt wird.
    registry.add("questlog.speech.max-characters", () -> "200");
  }

  @AfterAll
  static void stop() {
    stub.close();
  }

  @BeforeEach
  void clear() {
    jobs.deleteAll();
  }

  @Test
  void jobGoesFromTextToFinishedFile() throws IOException, InterruptedException {
    stub.answer(
            "/v1/audio/speech",
            json(200, "{\"id\":\"a1\",\"status\":\"PENDING\",\"retry_after\":0}"))
        .answer(
            "/v1/audio/tasks/a1",
            json(200, "{\"id\":\"a1\",\"status\":\"PROCESSING\",\"retry_after\":0}"),
            json(
                200,
                "{\"id\":\"a1\",\"status\":\"SUCCESS\",\"usage\":{\"input_characters\":11},"
                    + "\"url\":\""
                    + stub.url("/files/a1")
                    + "\"}"))
        .answer("/files/a1", file(MP3, Integer.MAX_VALUE));

    long jobId = speech.request("Guten Abend", Language.GERMAN);
    worker.advance();
    assertThat(speech.job(jobId))
        .get()
        .extracting(Speech.Job::status)
        .isEqualTo(JobStatus.SUBMITTED);
    worker.advance();
    worker.advance();

    Speech.Job job = speech.job(jobId).orElseThrow();
    assertThat(job.status()).isEqualTo(JobStatus.READY);
    assertThat(job.billedCharacters()).isEqualTo(11);
    assertThat(speech.audio(jobId))
        .get()
        .satisfies(p -> assertThat(Files.readAllBytes(p)).isEqualTo(MP3));
    assertThat(speech.audio(jobId).orElseThrow().getFileName().toString()).endsWith(".mp3");
  }

  @Test
  void whenMossFailsAtItselfTheSamePieceGoesOutAgain() throws IOException, InterruptedException {
    String failed =
        "{\"id\":\"f1\",\"status\":\"FAILED\","
            + "\"error\":{\"error_code\":14001,\"error_msg\":\"model request failed\"}}";
    stub.answer(
            "/v1/audio/speech",
            json(200, "{\"id\":\"f1\",\"status\":\"PENDING\",\"retry_after\":0}"))
        .answer(
            "/v1/audio/tasks/f1",
            json(200, failed),
            json(
                200,
                "{\"id\":\"f1\",\"status\":\"SUCCESS\",\"usage\":{\"input_characters\":11},"
                    + "\"url\":\""
                    + stub.url("/files/f1")
                    + "\"}"))
        .answer("/files/f1", file(MP3, Integer.MAX_VALUE));

    final long before = stub.posts();
    long jobId = speech.request("Guten Abend", Language.GERMAN);
    worker.advance(); // abschicken
    worker.advance(); // MOSS meldet: gescheitert – zurück in die Schlange
    assertThat(speech.job(jobId)).get().extracting(Speech.Job::status).isEqualTo(JobStatus.QUEUED);
    worker.advance(); // dasselbe Stück noch einmal abschicken
    worker.advance(); // diesmal fertig

    assertThat(speech.job(jobId).orElseThrow().status()).isEqualTo(JobStatus.READY);
    // Zweimal abgeschickt: der erste Anlauf und der zweite.
    assertThat(stub.posts() - before).isEqualTo(2);
  }

  @Test
  void whatKeepsFailingIsGivenUpOn() throws IOException, InterruptedException {
    stub.answer(
            "/v1/audio/speech",
            json(200, "{\"id\":\"f2\",\"status\":\"PENDING\",\"retry_after\":0}"))
        .answer(
            "/v1/audio/tasks/f2",
            json(
                200,
                "{\"id\":\"f2\",\"status\":\"FAILED\","
                    + "\"error\":{\"error_msg\":\"model request failed\"}}"));

    final long before = stub.posts();
    long jobId = speech.request("Immer kaputt", Language.GERMAN);
    for (int i = 0; i < 8; i++) {
      worker.advance();
    }

    assertThat(speech.job(jobId).orElseThrow().status()).isEqualTo(JobStatus.FAILED);
    // Drei Anläufe, dann Schluss – sonst liefe es endlos gegen eine Schnittstelle, die Geld kostet.
    assertThat(stub.posts() - before).isEqualTo(3);
  }

  @Test
  void theSameTextIsPaidForOnce() throws IOException, InterruptedException {
    stub.answer(
        "/v1/audio/speech", json(200, "{\"id\":\"b1\",\"status\":\"PENDING\",\"retry_after\":60}"));
    final long before = stub.posts();
    long first = speech.request("Einmal bezahlen", Language.GERMAN);
    worker.advance();
    long again = speech.request("Einmal bezahlen", Language.GERMAN);
    worker.advance();

    assertThat(again).isEqualTo(first);
    assertThat(stub.posts() - before).isEqualTo(1);
    assertThat(speech.request("Einmal bezahlen", Language.ENGLISH)).isNotEqualTo(first);
  }

  @Test
  void connectionLostAfterSendingIsNotRetried() throws IOException, InterruptedException {
    stub.answer("/v1/audio/speech", hangUp());
    final long before = stub.posts();

    long jobId = speech.request("Womöglich bezahlt", Language.GERMAN);
    worker.advance();
    worker.advance();

    assertThat(speech.job(jobId).orElseThrow().status()).isEqualTo(JobStatus.UNCLEAR);
    assertThat(stub.posts() - before).isEqualTo(1);
  }

  @Test
  void jobInterruptedWhileSendingBecomesUnclear() throws IOException, InterruptedException {
    long jobId = speech.request("Neustart beim Senden", Language.GERMAN);
    SpeechJob job = jobs.findById(jobId).orElseThrow();
    job.sending(Instant.now());
    jobs.save(job);
    long before = stub.posts();

    worker.advance();

    assertThat(speech.job(jobId).orElseThrow().status()).isEqualTo(JobStatus.UNCLEAR);
    assertThat(stub.posts()).isEqualTo(before);
  }

  @Test
  void longTextGoesToMossInPiecesAndBecomesOneFile() throws IOException, InterruptedException {
    byte[] first = tone(1);
    byte[] second = tone(2);
    stub.answer(
            "/v1/audio/speech",
            json(200, "{\"id\":\"t1\",\"status\":\"PENDING\",\"retry_after\":0}"),
            json(200, "{\"id\":\"t2\",\"status\":\"PENDING\",\"retry_after\":0}"))
        .answer(
            "/v1/audio/tasks/t1",
            json(
                200,
                "{\"id\":\"t1\",\"status\":\"SUCCESS\",\"usage\":{\"input_characters\":120},"
                    + "\"url\":\""
                    + stub.url("/files/t1")
                    + "\"}"))
        .answer(
            "/v1/audio/tasks/t2",
            json(
                200,
                "{\"id\":\"t2\",\"status\":\"SUCCESS\",\"usage\":{\"input_characters\":80},"
                    + "\"url\":\""
                    + stub.url("/files/t2")
                    + "\"}"))
        .answer("/files/t1", file(first, Integer.MAX_VALUE))
        .answer("/files/t2", file(second, Integer.MAX_VALUE));
    String text =
        "Ein Satz mit etlichen Wörtern darin. ".repeat(4).strip()
            + "\n\n"
            + "Noch ein Absatz mit etlichen Wörtern. ".repeat(4).strip();
    long before = stub.posts();

    long jobId = speech.request(text, Language.GERMAN);
    for (int round = 0; round < 6; round++) {
      worker.advance();
    }

    Speech.Job job = speech.job(jobId).orElseThrow();
    assertThat(stub.posts() - before).isEqualTo(2);
    assertThat(job.status()).isEqualTo(JobStatus.READY);
    assertThat(job.billedCharacters()).isEqualTo(200);
    Path audio = speech.audio(jobId).orElseThrow();
    assertThat(audio.getFileName().toString()).isEqualTo(jobId + ".mp3");
    assertThat(Files.size(audio)).isGreaterThan(Math.max(first.length, second.length));
    assertThat(
            Files.list(audio.getParent()).map(file -> String.valueOf(file.getFileName())).toList())
        .doesNotContain(jobId + "-1.mp3", jobId + "-2.mp3");
  }

  /** Eine echte kleine MP3, damit ffmpeg sie auch zusammenfügen kann. */
  private static byte[] tone(int seconds) throws IOException, InterruptedException {
    Path mp3 = Files.createTempFile("ton", ".mp3");
    Process ffmpeg =
        new ProcessBuilder(
                "ffmpeg",
                "-hide_banner",
                "-loglevel",
                "error",
                "-y",
                "-f",
                "lavfi",
                "-i",
                "sine=frequency=440:duration=" + seconds,
                "-ac",
                "1",
                "-b:a",
                "64k",
                mp3.toString())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start();
    assumeTrue(ffmpeg.waitFor() == 0, "ohne ffmpeg lässt sich das Zusammenfügen nicht prüfen");
    byte[] bytes = Files.readAllBytes(mp3);
    Files.delete(mp3);
    return bytes;
  }
}
