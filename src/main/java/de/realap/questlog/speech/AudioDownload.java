package de.realap.questlog.speech;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * Lädt die fertige Datei von MOSS. Das CDN lässt Downloads gern mittendrin hängen; deshalb wird
 * abgebrochen, wenn {@code stallTimeout} lang nichts kommt, und mit {@code Range} dort fortgesetzt,
 * wo es aufhörte.
 */
// Ein eigener Daemon-Thread als Wachhund, der hängende Downloads abbricht.
@SuppressWarnings("PMD.DoNotUseThreads")
@Component
class AudioDownload implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(AudioDownload.class);
  private static final int STATUS_OK = 200;
  private static final int PARTIAL = 206;
  private static final int RANGE_DONE = 416;
  private static final int BUFFER = 64 * 1024;

  private final SpeechProperties properties;
  private final HttpClient client;
  private final ScheduledExecutorService watchdog;

  AudioDownload(SpeechProperties properties) {
    this.properties = properties;
    this.client =
        HttpClient.newBuilder()
            .connectTimeout(properties.connectTimeout())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    this.watchdog =
        Executors.newSingleThreadScheduledExecutor(runnable -> {
          Thread thread = new Thread(runnable, "audio-download-watchdog");
          thread.setDaemon(true);
          return thread;
        });
  }

  @Override
  public void destroy() {
    watchdog.shutdownNow();
  }

  /**
   * Lädt nach {@code target}. Liegt dort schon ein Teil, geht es dort weiter.
   *
   * @throws MossException mit {@code RETRY}, wenn es nach allen Versuchen nicht vollständig ist
   */
  void fetch(URI url, Path target) throws InterruptedException {
    IOException last = null;
    for (int attempt = 1; attempt <= properties.downloadAttempts(); attempt++) {
      try {
        if (fetchOnce(url, target)) {
          return;
        }
      } catch (IOException e) {
        last = e;
        if (LOG.isInfoEnabled()) {
          LOG.info(
              "Download abgebrochen ({}), {} Bytes da", e.getClass().getSimpleName(), size(target));
        }
      }
      TimeUnit.MILLISECONDS.sleep(properties.pause().toMillis());
    }
    throw new MossException(MossException.Kind.RETRY, "Download unvollständig", last);
  }

  private boolean fetchOnce(URI url, Path target) throws IOException, InterruptedException {
    long have = size(target);
    HttpRequest.Builder request =
        HttpRequest.newBuilder(url).timeout(properties.requestTimeout()).GET();
    if (have > 0) {
      request.header("Range", "bytes=" + have + "-");
    }
    HttpResponse<InputStream> response =
        client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
    int status = response.statusCode();
    try (InputStream body = response.body()) {
      if (status == RANGE_DONE && have > 0) {
        return true;
      }
      if (status != STATUS_OK && status != PARTIAL) {
        throw new IOException("HTTP " + status);
      }
      long expected = response.headers().firstValueAsLong("content-length").orElse(-1);
      long copied = copy(body, target, status == PARTIAL);
      return expected < 0 || copied >= expected;
    }
  }

  /** Kopiert und bricht ab, wenn {@code stallTimeout} lang nichts kommt. */
  private long copy(InputStream body, Path target, boolean append) throws IOException {
    AtomicLong progress = new AtomicLong();
    AtomicLong lastSeen = new AtomicLong(-1);
    long period = properties.stallTimeout().toMillis();
    ScheduledFuture<?> guard =
        watchdog.scheduleAtFixedRate(
            () -> {
              if (progress.get() == lastSeen.getAndSet(progress.get())) {
                closeQuietly(body);
              }
            },
            period,
            period,
            TimeUnit.MILLISECONDS);
    try (OutputStream out =
        Files.newOutputStream(
            target,
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
            append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
      byte[] buffer = new byte[BUFFER];
      for (int read = body.read(buffer); read >= 0; read = body.read(buffer)) {
        out.write(buffer, 0, read);
        progress.addAndGet(read);
      }
      return progress.get();
    } finally {
      guard.cancel(false);
    }
  }

  private static void closeQuietly(InputStream body) {
    try {
      body.close();
    } catch (IOException e) {
      LOG.debug("Hängenden Download geschlossen");
    }
  }

  private static long size(Path file) {
    try {
      return Files.exists(file) ? Files.size(file) : 0;
    } catch (IOException e) {
      return 0;
    }
  }
}
