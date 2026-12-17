package de.realap.questlog.readlater;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Locale;
import java.util.Optional;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Holt eine fremde Seite, vorsichtig: mit Zeitlimit, höchstens 1 MB, höchstens vier Weiterleitungen
 * und nie ins eigene Netz. Was schiefgeht, ergibt einfach nichts.
 */
@Component
class PageFetcher {

  static final String USER_AGENT = "Mozilla/5.0 (compatible; Questlog Read Later)";
  private static final Logger LOG = LoggerFactory.getLogger(PageFetcher.class);
  private static final int MAX_BYTES = 1024 * 1024;
  private static final int MAX_REDIRECTS = 4;
  private static final int STATUS_OK = 200;
  private static final int REDIRECT_FIRST = 300;
  private static final int REDIRECT_LAST = 399;

  private final HttpClient client;
  private final ReadLaterProperties properties;

  PageFetcher(ReadLaterProperties properties) {
    this.properties = properties;
    this.client =
        HttpClient.newBuilder()
            .connectTimeout(properties.fetchTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
  }

  /** Die Seite als HTML-Dokument, oder nichts. */
  Optional<Document> html(URI start) {
    return body(start, "text/html,application/xhtml+xml")
        .map(bytes -> parse(bytes, start.toString()));
  }

  /** Den Inhalt als Bytes, oder nichts. */
  // Den Interrupt weiterzureichen ist hier richtig, PMD zählt das als Thread-Nutzung.
  @SuppressWarnings("PMD.DoNotUseThreads")
  Optional<byte[]> body(URI start, String accept) {
    try {
      return follow(start, accept);
    } catch (IOException | IllegalArgumentException e) {
      // Nur die Art des Fehlers: Adresse und Meldung kommen von außen und gehören nicht ins Log.
      if (LOG.isInfoEnabled()) {
        LOG.info("Abruf fehlgeschlagen: {}", e.getClass().getSimpleName());
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    return Optional.empty();
  }

  private Optional<byte[]> follow(URI start, String accept)
      throws IOException, InterruptedException {
    URI current = start;
    for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
      if (!allowed(current)) {
        LOG.info("Abruf abgelehnt: kein öffentliches Ziel");
        return Optional.empty();
      }
      HttpResponse<InputStream> response =
          client.send(request(current, accept), HttpResponse.BodyHandlers.ofInputStream());
      Optional<URI> next = redirectTarget(current, response);
      if (next.isEmpty()) {
        return read(response);
      }
      current = next.get();
    }
    return Optional.empty();
  }

  private static Optional<URI> redirectTarget(URI current, HttpResponse<InputStream> response)
      throws IOException {
    int status = response.statusCode();
    if (status < REDIRECT_FIRST || status > REDIRECT_LAST) {
      return Optional.empty();
    }
    response.body().close();
    return response.headers().firstValue("location").map(current::resolve);
  }

  private static Optional<byte[]> read(HttpResponse<InputStream> response) throws IOException {
    try (InputStream stream = response.body()) {
      return response.statusCode() == STATUS_OK
          ? Optional.of(stream.readNBytes(MAX_BYTES))
          : Optional.empty();
    }
  }

  private HttpRequest request(URI uri, String accept) {
    return HttpRequest.newBuilder(uri)
        .timeout(properties.fetchTimeout())
        .header("User-Agent", USER_AGENT)
        .header("Accept", accept)
        .header("Accept-Language", "de,en;q=0.8")
        .GET()
        .build();
  }

  private static Document parse(byte[] bytes, String baseUri) {
    try {
      return Jsoup.parse(new ByteArrayInputStream(bytes), null, baseUri);
    } catch (IOException e) {
      throw new IllegalStateException("Aus dem Speicher gelesen, kann nicht scheitern", e);
    }
  }

  /** Nur http und https, nur öffentliche Adressen: Read Later soll nicht ins eigene Netz sehen. */
  boolean allowed(URI uri) throws IOException {
    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
    if (!"http".equals(scheme) && !"https".equals(scheme) || uri.getHost() == null) {
      return false;
    }
    if (properties.allowPrivateHosts()) {
      return true;
    }
    for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
      if (isPrivate(address)) {
        return false;
      }
    }
    return true;
  }

  private static boolean isPrivate(InetAddress address) {
    return address.isLoopbackAddress()
        || address.isAnyLocalAddress()
        || address.isLinkLocalAddress()
        || address.isSiteLocalAddress()
        || address.isMulticastAddress()
        || address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc;
  }
}
