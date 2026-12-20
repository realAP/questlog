package de.realap.questlog.speech;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalInt;

/**
 * Erkennt das Format einer Audiodatei an ihren ersten Bytes. MOSS liefert asynchron nicht unbedingt
 * das bestellte Format (bestellt MP3, kam WAV), also zählt der Inhalt.
 */
final class AudioFile {

  private static final int HEAD = 12;
  private static final int WAV_HEADER = 44;
  private static final long RIFF_UNKNOWN = 0xFFFF_FFFFL;
  private static final int MASK = 0xFF;
  private static final int SCAN = 4096;
  private static final int BYTE_RATE = 28;
  private static final int ID3_HEADER = 10;
  private static final int SEVEN = 0x7F;
  private static final int[] MPEG1_L3 = {
    0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320
  };
  private static final int[] MPEG2_L3 = {
    0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160
  };
  static final String WAV = "wav";

  private AudioFile() {}

  /** Dateiendung passend zum Inhalt, oder {@code bin}. */
  static String extension(Path file) throws IOException {
    byte[] head;
    try (InputStream stream = Files.newInputStream(file)) {
      head = stream.readNBytes(HEAD);
    }
    if (startsWith(head, 0, "RIFF") && startsWith(head, 8, "WAVE")) {
      return WAV;
    }
    if (startsWith(head, 0, "ID3") || isMpegFrame(head)) {
      return "mp3";
    }
    if (startsWith(head, 0, "fLaC")) {
      return "flac";
    }
    if (startsWith(head, 0, "OggS")) {
      return "ogg";
    }
    return "bin";
  }

  /** Ob eine WAV so lang ist, wie ihr Kopf sagt. Fehlt die Angabe, gilt sie als vollständig. */
  static boolean wavComplete(Path file) throws IOException {
    long size = Files.size(file);
    if (size <= WAV_HEADER) {
      return false;
    }
    byte[] head;
    try (InputStream stream = Files.newInputStream(file)) {
      head = stream.readNBytes(8);
    }
    long riff = ByteBuffer.wrap(head, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & RIFF_UNKNOWN;
    return riff == RIFF_UNKNOWN || riff + 8 == size;
  }

  /**
   * Spieldauer in Sekunden, aus dem Kopf gelesen: bei WAV aus den Bytes pro Sekunde, bei MP3 aus
   * der Bitrate des ersten Frames (konstant, so schreibt ffmpeg sie). Sonst leer.
   */
  static OptionalInt seconds(Path file) throws IOException {
    long size = Files.size(file);
    byte[] head;
    try (InputStream stream = Files.newInputStream(file)) {
      head = stream.readNBytes(SCAN);
    }
    if (startsWith(head, 0, "RIFF") && startsWith(head, 8, "WAVE") && head.length >= WAV_HEADER) {
      int byteRate = ByteBuffer.wrap(head, BYTE_RATE, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
      return byteRate > 0
          ? OptionalInt.of((int) ((size - WAV_HEADER) / byteRate))
          : OptionalInt.empty();
    }
    int start = 0;
    if (startsWith(head, 0, "ID3") && head.length >= ID3_HEADER) {
      start =
          ID3_HEADER
              + ((head[6] & SEVEN) << 21
                  | (head[7] & SEVEN) << 14
                  | (head[8] & SEVEN) << 7
                  | head[9] & SEVEN);
    }
    int kbps = mp3Kbps(file, start);
    return kbps > 0
        ? OptionalInt.of((int) ((size - start) * 8 / (kbps * 1000L)))
        : OptionalInt.empty();
  }

  private static int mp3Kbps(Path file, int start) throws IOException {
    byte[] frame;
    try (InputStream stream = Files.newInputStream(file)) {
      stream.skipNBytes(start);
      frame = stream.readNBytes(SCAN);
    }
    for (int i = 0; i + 2 < frame.length; i++) {
      int kbps = layer3Kbps(frame, i);
      if (kbps > 0) {
        return kbps;
      }
    }
    return 0;
  }

  /** Bitrate, falls an dieser Stelle ein Layer-III-Frame beginnt, sonst 0. */
  private static int layer3Kbps(byte[] frame, int start) {
    if ((frame[start] & MASK) != MASK || (frame[start + 1] & 0xE0) != 0xE0) {
      return 0;
    }
    int version = frame[start + 1] >> 3 & 3;
    int layer = frame[start + 1] >> 1 & 3;
    int index = frame[start + 2] >> 4 & 0x0F;
    if (layer != 1 || index == 0 || index == 15 || version == 1) {
      return 0;
    }
    return version == 3 ? MPEG1_L3[index] : MPEG2_L3[index];
  }

  private static boolean isMpegFrame(byte[] head) {
    return head.length > 1 && (head[0] & MASK) == MASK && (head[1] & 0xE0) == 0xE0;
  }

  private static boolean startsWith(byte[] head, int offset, String magic) {
    if (head.length < offset + magic.length()) {
      return false;
    }
    for (int i = 0; i < magic.length(); i++) {
      if (head[offset + i] != magic.charAt(i)) {
        return false;
      }
    }
    return true;
  }
}
