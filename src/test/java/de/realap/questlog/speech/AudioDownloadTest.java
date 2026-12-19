package de.realap.questlog.speech;

import static de.realap.questlog.speech.MossStub.file;
import static de.realap.questlog.speech.MossStub.stall;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Downloads, die abbrechen oder hängen, gehen dort weiter, wo sie aufhörten. */
class AudioDownloadTest {

  @TempDir Path dir;
  private MossStub stub;
  private AudioDownload download;

  @BeforeEach
  void start() throws IOException {
    stub = MossStub.start();
    download = new AudioDownload(MossClientTest.properties(URI.create(stub.url("/v1")), dir));
  }

  @AfterEach
  void stop() {
    download.destroy();
    stub.close();
  }

  @Test
  void resumesBrokenDownloadWhereItStopped() throws IOException, InterruptedException {
    byte[] audio = bytes(200_000);
    stub.answer("/a", file(audio, 70_000), file(audio, Integer.MAX_VALUE));
    Path target = dir.resolve("1.part");

    download.fetch(URI.create(stub.url("/a")), target);

    assertThat(Files.readAllBytes(target)).isEqualTo(audio);
    assertThat(stub.requests().get(1).range()).startsWith("bytes=").isNotEqualTo("bytes=0-");
  }

  @Test
  void abortsHangingDownloadAndContinues() throws IOException, InterruptedException {
    byte[] audio = bytes(50_000);
    stub.answer("/h", stall(audio, 10_000, 3_000), file(audio, Integer.MAX_VALUE));
    Path target = dir.resolve("2.part");

    download.fetch(URI.create(stub.url("/h")), target);

    assertThat(Files.readAllBytes(target)).isEqualTo(audio);
    assertThat(stub.requests().get(1).range()).isEqualTo("bytes=10000-");
  }

  private static byte[] bytes(int size) {
    byte[] data = new byte[size];
    for (int i = 0; i < size; i++) {
      data[i] = (byte) (i * 31 + i / 256);
    }
    return data;
  }
}
