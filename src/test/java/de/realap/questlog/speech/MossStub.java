package de.realap.questlog.speech;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Nachgebaute MOSS-API, mit den Macken des echten CDNs auf Abruf. */
final class MossStub implements AutoCloseable {

  private final HttpServer server;
  private final List<Seen> log = new CopyOnWriteArrayList<>();
  private final Set<String> paths = ConcurrentHashMap.newKeySet();

  /** Eine Antwort auf eine Anfrage. */
  @FunctionalInterface
  interface Reply {
    void answer(HttpExchange exchange) throws IOException;
  }

  /** Was der Stub gesehen hat. */
  record Seen(String method, String path, String range, String auth, String body) {}

  private MossStub(HttpServer server) {
    this.server = server;
  }

  static MossStub start() throws IOException {
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.start();
    return new MossStub(server);
  }

  /** Beantwortet {@code path} der Reihe nach mit {@code replies}; die letzte gilt danach immer. */
  MossStub answer(String path, Reply... replies) {
    if (!paths.add(path)) {
      server.removeContext(path);
    }
    AtomicInteger calls = new AtomicInteger();
    server.createContext(
        path,
        exchange -> {
          String body =
              new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
          log.add(
              new Seen(
                  exchange.getRequestMethod(),
                  exchange.getRequestURI().getPath(),
                  exchange.getRequestHeaders().getFirst("Range"),
                  exchange.getRequestHeaders().getFirst("Authorization"),
                  body));
          Reply reply = replies[Math.min(calls.getAndIncrement(), replies.length - 1)];
          reply.answer(exchange);
          exchange.close();
        });
    return this;
  }

  static Reply json(int status, String body) {
    return exchange -> {
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, bytes.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(bytes);
      }
    };
  }

  /** Nimmt die Anfrage an und legt ohne Antwort auf, wie das CDN mitten in der Übertragung. */
  static Reply hangUp() {
    return exchange -> {};
  }

  /** Liefert {@code data}, beachtet {@code Range}, bricht aber nach {@code cut} Bytes ab. */
  static Reply file(byte[] data, int cut) {
    return exchange -> {
      String range = exchange.getRequestHeaders().getFirst("Range");
      int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D", ""));
      int length = data.length - from;
      exchange.sendResponseHeaders(range == null ? 200 : 206, length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(data, from, Math.min(length, Math.max(cut, 0)));
        out.flush();
      }
    };
  }

  /** Liefert die ersten {@code cut} Bytes und schweigt dann {@code millis} lang. */
  @SuppressWarnings("PMD.DoNotUseThreads")
  static Reply stall(byte[] data, int cut, long millis) {
    return exchange -> {
      exchange.sendResponseHeaders(200, data.length);
      OutputStream out = exchange.getResponseBody();
      out.write(data, 0, cut);
      out.flush();
      try {
        Thread.sleep(millis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    };
  }

  String url(String path) {
    return "http://localhost:" + server.getAddress().getPort() + path;
  }

  List<Seen> requests() {
    return List.copyOf(log);
  }

  long posts() {
    return log.stream().filter(s -> "POST".equals(s.method())).count();
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
