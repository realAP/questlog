package de.realap.questlog.readlater;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Eine Adresse, wie Read Later sie speichert: einmal so, wie sie hereinkam, und einmal in einer
 * einheitlichen Form. Zwei Adressen, die auf dasselbe zeigen, bekommen dieselbe einheitliche Form.
 * Daran erkennt Read Later, dass ein Link schon da ist.
 */
record LinkAddress(String original, String normalized) {

  private static final String HTTPS = "https://";
  private static final Set<String> TRACKING =
      Set.of("fbclid", "gclid", "mc_cid", "mc_eid", "igshid", "ref", "ref_src", "source");
  private static final String YOUTUBE = "youtube.com";
  private static final String YOUTU_BE = "youtu.be";
  private static final int SHORT_ID = 11;
  private static final int HTTP_PORT = 80;
  private static final int HTTPS_PORT = 443;

  /**
   * Liest eine eingegebene Adresse.
   *
   * @param input was jemand eingefügt hat, auch ohne {@code https://}
   * @return die Adresse in beiden Formen
   * @throws IllegalArgumentException wenn daraus keine Web-Adresse wird
   */
  static LinkAddress parse(String input) {
    if (input == null || input.isBlank()) {
      throw new IllegalArgumentException("Leere Adresse");
    }
    String trimmed = input.trim();
    URI uri = toUri(trimmed.contains("://") ? trimmed : HTTPS + trimmed);
    String host = host(uri);
    String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
    if (!"http".equals(scheme) && !"https".equals(scheme)) {
      throw new IllegalArgumentException("Nur http und https");
    }
    return new LinkAddress(trimmed, normalize(host, uri));
  }

  private static URI toUri(String value) {
    try {
      return new URI(value);
    } catch (URISyntaxException e) {
      throw new IllegalArgumentException("Keine gültige Adresse", e);
    }
  }

  private static String host(URI uri) {
    String host = uri.getHost();
    if (host == null || host.isBlank()) {
      throw new IllegalArgumentException("Adresse ohne Host");
    }
    return host.toLowerCase(Locale.ROOT).replaceFirst("^(www|m)\\.", "");
  }

  /** Alles weg, was auf dieselbe Seite zeigt: Fragment, Tracking, Schreibweise, YouTube-Formen. */
  private static String normalize(String host, URI uri) {
    String path = uri.getPath() == null ? "" : uri.getPath();
    if (host.endsWith(YOUTU_BE) || host.endsWith(YOUTUBE)) {
      String video = videoId(host, path, uri.getRawQuery());
      if (video != null) {
        return HTTPS + YOUTUBE + "/watch?v=" + video;
      }
    }
    String query = keepRealParameters(uri.getRawQuery());
    String cleanPath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    return HTTPS + withPort(host, uri.getPort()) + cleanPath + (query.isEmpty() ? "" : "?" + query);
  }

  /** Ein Port bleibt nur, wenn er vom Üblichen abweicht. */
  private static String withPort(String host, int port) {
    return port < 0 || port == HTTP_PORT || port == HTTPS_PORT ? host : host + ":" + port;
  }

  /** Tracking-Parameter fliegen, der Rest bleibt in fester Reihenfolge. */
  private static String keepRealParameters(String rawQuery) {
    if (rawQuery == null || rawQuery.isBlank()) {
      return "";
    }
    return Arrays.stream(rawQuery.split("&"))
        .filter(part -> !part.isBlank())
        .filter(part -> !isTracking(name(part)))
        .sorted()
        .collect(Collectors.joining("&"));
  }

  private static boolean isTracking(String name) {
    return name.startsWith("utm_") || TRACKING.contains(name);
  }

  private static String name(String parameter) {
    int equals = parameter.indexOf('=');
    return (equals < 0 ? parameter : parameter.substring(0, equals)).toLowerCase(Locale.ROOT);
  }

  /** Die Kennung des Videos, egal ob youtu.be, /shorts/, /embed/ oder ?v=. */
  private static String videoId(String host, String path, String rawQuery) {
    if (host.endsWith(YOUTU_BE)) {
      return segmentAfter(path, "");
    }
    for (String folder : List.of("/shorts/", "/embed/", "/live/", "/v/")) {
      if (path.startsWith(folder)) {
        return segmentAfter(path, folder);
      }
    }
    return videoParameter(rawQuery);
  }

  private static String videoParameter(String rawQuery) {
    if (rawQuery == null) {
      return null;
    }
    return Arrays.stream(rawQuery.split("&"))
        .filter(part -> "v".equals(name(part)) && part.length() > 2)
        .map(part -> part.substring(2))
        .findFirst()
        .orElse(null);
  }

  private static String segmentAfter(String path, String folder) {
    String rest = path.substring(folder.length()).replaceFirst("^/", "");
    int slash = rest.indexOf('/');
    String video = slash < 0 ? rest : rest.substring(0, slash);
    return video.isBlank() || video.length() > SHORT_ID ? null : video;
  }
}
