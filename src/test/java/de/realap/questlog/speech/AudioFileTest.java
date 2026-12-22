package de.realap.questlog.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Format am Inhalt erkennen, nicht an dem, was bestellt war. */
class AudioFileTest {

  @TempDir Path dir;

  @Test
  void recognisesFormatsByTheirFirstBytes() throws IOException {
    assertThat(AudioFile.extension(write("a", wav(100, 100)))).isEqualTo("wav");
    assertThat(AudioFile.extension(write("b", new byte[] {'I', 'D', '3', 4, 0, 0})))
        .isEqualTo("mp3");
    assertThat(AudioFile.extension(write("c", new byte[] {(byte) 0xFF, (byte) 0xFB, 0, 0})))
        .isEqualTo("mp3");
    assertThat(AudioFile.extension(write("d", new byte[] {'f', 'L', 'a', 'C', 0})))
        .isEqualTo("flac");
    assertThat(AudioFile.extension(write("e", new byte[] {'<', 'h', 't', 'm', 'l'})))
        .isEqualTo("bin");
  }

  @Test
  void wavIsCompleteOnlyWhenItsHeaderSaysSo() throws IOException {
    assertThat(AudioFile.wavComplete(write("ganz", wav(1000, 1000)))).isTrue();
    assertThat(AudioFile.wavComplete(write("halb", wav(1000, 400)))).isFalse();
  }

  private static byte[] wav(int declaredData, int actualData) {
    ByteBuffer buffer = ByteBuffer.allocate(44 + actualData).order(ByteOrder.LITTLE_ENDIAN);
    buffer
        .put("RIFF".getBytes(StandardCharsets.US_ASCII))
        .putInt(36 + declaredData)
        .put("WAVE".getBytes(StandardCharsets.US_ASCII));
    return buffer.array();
  }

  private Path write(String name, byte[] data) throws IOException {
    return Files.write(dir.resolve(name), data);
  }
}
