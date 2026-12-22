package de.realap.questlog.readlater;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Ein kleiner HTTP-Server auf einem freien Port, damit Tests nichts im Internet abrufen. */
final class StubServer implements AutoCloseable {

  private static final int STATUS_OK = 200;
  private final HttpServer server;
  private final List<String> seen = new ArrayList<>();
  private final List<String> sent = new ArrayList<>();
  private final Set<String> paths = new HashSet<>();

  private StubServer(HttpServer server) {
    this.server = server;
  }

  static StubServer start() throws IOException {
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.start();
    return new StubServer(server);
  }

  /** Antwortet unter {@code path}; eine frühere Antwort dort wird ersetzt. */
  StubServer answer(String path, int status, String contentType, String body) {
    if (!paths.add(path)) {
      server.removeContext(path);
    }
    server.createContext(
        path,
        exchange -> {
          seen.add(exchange.getRequestURI().toString());
          sent.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", contentType);
          exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
          }
        });
    return this;
  }

  // Ein langsamer Server lässt sich nur mit Warten nachstellen.
  @SuppressWarnings("PMD.DoNotUseThreads")
  StubServer slow(String path, long millis) {
    server.createContext(
        path,
        exchange -> {
          try {
            Thread.sleep(millis);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          exchange.sendResponseHeaders(STATUS_OK, -1);
          exchange.close();
        });
    return this;
  }

  StubServer redirect(String path, String location) {
    server.createContext(
        path,
        exchange -> {
          exchange.getResponseHeaders().add("Location", location);
          exchange.sendResponseHeaders(301, -1);
          exchange.close();
        });
    return this;
  }

  String url(String path) {
    return "http://localhost:" + server.getAddress().getPort() + path;
  }

  List<String> received() {
    return List.copyOf(seen);
  }

  /** Was in den Anfragen stand, in derselben Reihenfolge wie {@link #received()}. */
  List<String> bodies() {
    return List.copyOf(sent);
  }

  @Override
  public void close() {
    server.stop(0);
  }
}
