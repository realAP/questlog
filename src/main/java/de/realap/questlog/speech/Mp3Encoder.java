package de.realap.questlog.speech;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

  /** Die MP3 neben der WAV, oder nichts, wenn es nicht ging. Die WAV bleibt liegen. */
  Optional<Path> encode(Path wav, Path mp3) throws InterruptedException {
    ProcessBuilder builder =
        new ProcessBuilder(
                "ffmpeg",
                "-hide_banner",
                "-loglevel",
                "error",
                "-y",
                "-i",
                wav.toString(),
                "-ac",
                "1",
                "-b:a",
                properties.mp3Bitrate(),
                mp3.toString())
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD);
    try {
      Process process = builder.start();
      if (!process.waitFor(MAX_MINUTES, TimeUnit.MINUTES)) {
        process.destroyForcibly();
        LOG.warn("ffmpeg brauchte zu lange, die WAV bleibt");
        return Optional.empty();
      }
      if (process.exitValue() == 0 && Files.size(mp3) > 0) {
        return Optional.of(mp3);
      }
      if (LOG.isWarnEnabled()) {
        LOG.warn("ffmpeg scheiterte (Exit {}), die WAV bleibt", process.exitValue());
      }
    } catch (IOException e) {
      if (LOG.isWarnEnabled()) {
        LOG.warn("ffmpeg nicht verfügbar, die WAV bleibt: {}", e.getClass().getSimpleName());
      }
    }
    return Optional.empty();
  }
}
