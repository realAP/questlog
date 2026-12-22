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

/** Spieldauer aus dem Dateikopf. */
class AudioLengthTest {

  @TempDir private Path dir;

  @Test
  void mp3LengthFollowsFromTheBitrate() throws IOException {
    // MPEG-2 Layer III, 64 kbit/s (Index 8), mono: 8000 Bytes je Sekunde
    byte[] data = new byte[8000 * 90];
    data[0] = (byte) 0xFF;
    data[1] = (byte) 0xF3;
    data[2] = (byte) 0x80;
    Path file = Files.write(dir.resolve("a.mp3"), data);

    assertThat(AudioFile.seconds(file)).hasValue(90);
  }

  @Test
  void wavLengthFollowsFromTheByteRate() throws IOException {
    int byteRate = 48_000;
    ByteBuffer head = ByteBuffer.allocate(44 + byteRate * 12).order(ByteOrder.LITTLE_ENDIAN);
    head.put("RIFF".getBytes(StandardCharsets.US_ASCII))
        .putInt(0)
        .put("WAVE".getBytes(StandardCharsets.US_ASCII));
    head.position(28);
    head.putInt(byteRate);
    Path file = Files.write(dir.resolve("a.wav"), head.array());

    assertThat(AudioFile.seconds(file)).hasValue(12);
  }
}
