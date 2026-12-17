package de.realap.questlog.push.internal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Ein Gerät, das Benachrichtigungen empfangen will. Der Endpunkt ist der Schlüssel. */
@Entity
@Table(name = "push_subscription")
class PushSubscriptionEntity {

  @Id private String endpoint;

  private String p256dh;

  private String auth;

  // Die Datenbank setzt den Zeitpunkt selbst (default now()).
  @Column(name = "created_at", insertable = false, updatable = false)
  private java.time.Instant createdAt;

  protected PushSubscriptionEntity() {
    // für JPA
  }

  PushSubscriptionEntity(String endpoint, String p256dh, String auth) {
    this.endpoint = endpoint;
    this.p256dh = p256dh;
    this.auth = auth;
  }

  String getEndpoint() {
    return endpoint;
  }

  String getP256dh() {
    return p256dh;
  }

  String getAuth() {
    return auth;
  }

  void update(String newP256dh, String newAuth) {
    this.p256dh = newP256dh;
    this.auth = newAuth;
  }
}
