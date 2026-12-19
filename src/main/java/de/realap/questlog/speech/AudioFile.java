package de.realap.questlog.speech;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Erkennt das Format einer Audiodatei an ihren ersten Bytes. MOSS liefert asynchron nicht unbedingt
 * das bestellte Format (bestellt MP3, kam WAV), also zählt der Inhalt.
 */
final class AudioFile {

  private static final int HEAD = 12;
  private static final int WAV_HEADER = 44;
  private static final long RIFF_UNKNOWN = 0xFFFF_FFFFL;
  private static final int MASK = 0xFF;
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
