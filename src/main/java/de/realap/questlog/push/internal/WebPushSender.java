package de.realap.questlog.push.internal;

import de.realap.questlog.push.PushMessage;
import de.realap.questlog.push.PushSender;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Verschickt Nachrichten per Web Push an jedes Gerät mit Abo. */
@Component
class WebPushSender implements PushSender {

  private static final Logger LOG = LoggerFactory.getLogger(WebPushSender.class);
  private static final int GONE = 410;
  private static final int NOT_FOUND = 404;
  private static final int FIRST_NON_SUCCESS = 300;

  private final PushSubscriptionRepository subscriptions;
  private final JsonMapper json;
  private final WebPush push;
  private final HttpClient http =
      HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

  WebPushSender(
      PushSubscriptionRepository subscriptions, JsonMapper json, PushProperties properties) {
    this.subscriptions = subscriptions;
    this.json = json;
    this.push =
        properties.enabled()
            ? new WebPush(properties.publicKey(), properties.privateKey(), properties.subject())
            : null;
  }

  @Override
  public boolean enabled() {
    return push != null;
  }

  @Override
  @Transactional
  public void sendToAllDevices(PushMessage message) {
    if (push == null) {
      return;
    }
    byte[] payload =
        json.writeValueAsBytes(
            Map.of(
                "title", message.title(),
                "body", message.body(),
                "url", message.url(),
                "tag", message.tag()));
    subscriptions.findAll().forEach(subscription -> send(subscription, payload));
  }

  // Den Interrupt weiterzureichen ist hier richtig, PMD zählt das als Thread-Nutzung.
  @SuppressWarnings("PMD.DoNotUseThreads")
  private void send(PushSubscriptionEntity subscription, byte[] payload) {
    URI endpoint = URI.create(subscription.getEndpoint());
    HttpRequest request =
        HttpRequest.newBuilder(endpoint)
            .timeout(Duration.ofSeconds(20))
            .header("Authorization", push.authorization(endpoint, Instant.now()))
            .header("Content-Encoding", "aes128gcm")
            .header("Content-Type", "application/octet-stream")
            .header("TTL", "86400")
            .POST(
                HttpRequest.BodyPublishers.ofByteArray(
                    push.encrypt(payload, subscription.getP256dh(), subscription.getAuth())))
            .build();
    try {
      HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
      int status = response.statusCode();
      if (status == GONE || status == NOT_FOUND) {
        subscriptions.deleteById(subscription.getEndpoint());
        LOG.info("Abgelaufenes Push-Abo entfernt");
      } else if (status >= FIRST_NON_SUCCESS && LOG.isWarnEnabled()) {
        LOG.warn("Push abgelehnt, HTTP {}", status);
      }
    } catch (IOException e) {
      LOG.warn("Push-Dienst nicht erreichbar", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
