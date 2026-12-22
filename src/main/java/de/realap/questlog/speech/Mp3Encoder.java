package de.realap.questlog.speech;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Wandelt WAV mit ffmpeg in MP3 (mono) um. Eine WAV von MOSS hat rund 11,5 MB pro Minute, als MP3
 * mit 64 kbit/s unter 0,5 MB. Fehlt ffmpeg, bleibt es bei der WAV.
 */
@Component
class Mp3Encoder {

  private static final Logger LOG = LoggerFactory.getLogger(Mp3Encoder.class);
  private static final long MAX_MINUTES = 15;

  private final SpeechProperties properties;

  Mp3Encoder(SpeechProperties properties) {
    this.properties = properties;
  }

  /**
   * Hängt fertige MP3-Teile ohne neues Kodieren aneinander. Alle Teile kommen vom selben Modell mit
   * derselben Bitrate, darum reicht Kopieren.
   *
   * @return die ganze Datei, oder nichts; dann bleiben die Teile liegen
   */
  Optional<Path> concat(List<Path> pieces, Path whole) throws InterruptedException {
    Path list = whole.resolveSibling(whole.getFileName() + ".liste");
    try {
      StringBuilder lines = new StringBuilder(pieces.size() * 64);
      for (Path piece : pieces) {
        // Der concat-Demuxer liest Pfade in Hochkommas; Hochkommas im Namen gibt es hier nicht.
        lines.append("file '").append(piece.toAbsolutePath()).append("'\n");
      }
      Files.writeString(list, lines.toString());
      boolean fertig =
          run("-f", "concat", "-safe", "0", "-i", list.toString(), "-c", "copy", whole.toString());
      return fertig && Files.size(whole) > 0 ? Optional.of(whole) : Optional.empty();
    } catch (IOException e) {
      LOG.warn("Teile ließen sich nicht zusammenfügen: {}", e.getClass().getSimpleName());
      return Optional.empty();
    } finally {
      try {
        Files.deleteIfExists(list);
      } catch (IOException e) {
        LOG.debug("Liste blieb liegen");
      }
    }
  }

  /** Die MP3 neben der WAV, oder nichts, wenn es nicht ging. Die WAV bleibt liegen. */
  Optional<Path> encode(Path wav, Path mp3) throws InterruptedException {
    try {
      boolean fertig =
          run("-i", wav.toString(), "-ac", "1", "-b:a", properties.mp3Bitrate(), mp3.toString());
      return fertig && Files.size(mp3) > 0 ? Optional.of(mp3) : Optional.empty();
    } catch (IOException e) {
      LOG.warn("MP3 nicht lesbar, die WAV bleibt: {}", e.getClass().getSimpleName());
      return Optional.empty();
    }
  }

  /** Ruft ffmpeg auf und sagt, ob es glatt lief. */
  private boolean run(String... arguments) throws InterruptedException {
    List<String> command = new ArrayList<>(arguments.length + 5);
    command.addAll(List.of("ffmpeg", "-hide_banner", "-loglevel", "error", "-y"));
    command.addAll(List.of(arguments));
    try {
      Process process =
          new ProcessBuilder(command)
              .redirectErrorStream(true)
              .redirectOutput(ProcessBuilder.Redirect.DISCARD)
              .start();
      if (!process.waitFor(MAX_MINUTES, TimeUnit.MINUTES)) {
        process.destroyForcibly();
        LOG.warn("ffmpeg brauchte zu lange");
        return false;
      }
      if (process.exitValue() != 0 && LOG.isWarnEnabled()) {
        LOG.warn("ffmpeg scheiterte (Exit {})", process.exitValue());
      }
      return process.exitValue() == 0;
    } catch (IOException e) {
      if (LOG.isWarnEnabled()) {
        LOG.warn("ffmpeg nicht verfügbar: {}", e.getClass().getSimpleName());
      }
      return false;
    }
  }
}
