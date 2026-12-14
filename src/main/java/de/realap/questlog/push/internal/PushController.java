package de.realap.questlog.push.internal;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Was der Browser braucht, um Benachrichtigungen zu abonnieren. */
@RestController
class PushController {

  private final PushSubscriptionRepository subscriptions;
  private final PushProperties properties;

  PushController(PushSubscriptionRepository subscriptions, PushProperties properties) {
    this.subscriptions = subscriptions;
    this.properties = properties;
  }

  /** Der öffentliche VAPID-Schlüssel; ohne eingerichtetes Push gibt es ihn nicht. */
  @GetMapping("/push/schluessel")
  ResponseEntity<String> publicKey() {
    return properties.enabled()
        ? ResponseEntity.ok(properties.publicKey())
        : ResponseEntity.notFound().build();
  }

  @PostMapping("/push/abo")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Transactional
  void subscribe(@RequestBody SubscriptionBody subscription) {
    if (subscription.endpoint() == null
        || !subscription.endpoint().startsWith("https://")
        || subscription.keys() == null
        || subscription.keys().p256dh() == null
        || subscription.keys().auth() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    var keys = subscription.keys();
    subscriptions
        .findById(subscription.endpoint())
        .ifPresentOrElse(
            existing -> existing.update(keys.p256dh(), keys.auth()),
            () ->
                subscriptions.save(
                    new PushSubscriptionEntity(
                        subscription.endpoint(), keys.p256dh(), keys.auth())));
  }

  /** Das Abo, wie der Browser es liefert. */
  record SubscriptionBody(String endpoint, Keys keys) {

    /** Die beiden Schlüssel des Geräts. */
    record Keys(String p256dh, String auth) {}
  }
}
