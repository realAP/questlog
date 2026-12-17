package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Titel nachladen gegen einen lokalen Stub-Server; Fehler lassen den Eintrag, wie er ist. */
class TitleLoaderTest {

  private StubServer server;
  private TitleLoader loader;

  private static ReadLaterProperties properties(boolean allowPrivate) {
    return new ReadLaterProperties(
        "",
        true,
        allowPrivate,
        Duration.ofDays(45),
        URI.create("http://unused"),
        Duration.ofMillis(500));
  }

  @BeforeEach
  void start() throws IOException {
    server = StubServer.start();
    var props = properties(true);
    loader = new TitleLoader(new PageFetcher(props), null, props, JsonMapper.builder().build());
  }

  @AfterEach
  void stop() {
    server.close();
  }

  private ReadLaterItem item(String path) {
    return new ReadLaterItem(LinkAddress.parse(server.url(path)), Instant.now());
  }

  @Test
  void prefersOpenGraphTitle() {
    server.answer(
        "/og",
        200,
        "text/html; charset=utf-8",
        "<html><head><meta property=\"og:title\" content=\"Queue zurück nach Postgres\">"
            + "<title>Blog | Queue</title></head></html>");

    assertThat(loader.titleOf(item("/og"))).contains("Queue zurück nach Postgres");
  }

  @Test
  void fallsBackToTheTitleElementAndDecodesEntities() {
    server.answer("/plain", 200, "text/html", "<title>  CRDTs &amp; du\n </title>");

    assertThat(loader.titleOf(item("/plain"))).contains("CRDTs & du");
  }

  @Test
  void followsRedirects() {
    server.answer("/ziel", 200, "text/html", "<title>Angekommen</title>");
    server.redirect("/kurz", server.url("/ziel"));

    assertThat(loader.titleOf(item("/kurz"))).contains("Angekommen");
  }

  @Test
  void notFoundGivesNoTitle() {
    server.answer("/weg", 404, "text/html", "<title>Nicht gefunden</title>");

    assertThat(loader.titleOf(item("/weg"))).isEmpty();
  }

  @Test
  void timeoutGivesNoTitle() {
    server.slow("/langsam", 2000);

    assertThat(loader.titleOf(item("/langsam"))).isEmpty();
  }

  // Gerade die festen Adressen des eigenen Netzes müssen abgelehnt werden.
  @Test
  void neverLooksIntoTheOwnNetwork() throws IOException {
    var fetcher = new PageFetcher(properties(false));

    assertThat(fetcher.allowed(URI.create("http://127.0.0.1:8080/actuator"))).isFalse();
    assertThat(fetcher.allowed(URI.create("http://localhost/"))).isFalse();
    assertThat(fetcher.allowed(URI.create("http://192.168.1.10/"))).isFalse();
    assertThat(fetcher.allowed(URI.create("http://10.0.0.1/"))).isFalse();
    assertThat(fetcher.allowed(URI.create("http://[::1]/"))).isFalse();
    assertThat(fetcher.allowed(URI.create("file:///etc/passwd"))).isFalse();
  }
}
