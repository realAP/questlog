package de.realap.questlog.readlater;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Ein Beitrag im Gespräch über einen Artikel. Eine Frage steht hier, bevor die KI geantwortet hat;
 * ihre Antwort ist eine eigene Zeile und bleibt leer, solange sie unterwegs ist.
 */
@Entity
@Table(name = "chat_message")
class ChatMessage {

  /** Wer geschrieben hat. */
  static final String USER = "USER";

  /** Die KI. */
  static final String ANSWER = "KI";

  @Id
  @Column(name = "id")
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long messageId;

  @Column(name = "item_id")
  private Long itemId;

  @Column(name = "role")
  private String role;

  @Column(name = "text")
  private String text;

  @Column(name = "asked_at")
  private Instant askedAt;

  @Column(name = "failed")
  private boolean failed;

  protected ChatMessage() {
    // für JPA
  }

  private ChatMessage(Long itemId, String role, String text, Instant askedAt) {
    this.itemId = itemId;
    this.role = role;
    this.text = text;
    this.askedAt = askedAt;
  }

  /**
   * Eine Frage. Ohne Artikel ({@code itemId} leer) gehört sie zum übergeordneten Gespräch über die
   * ganze Sammlung.
   */
  static ChatMessage question(Long itemId, String text, Instant now) {
    return new ChatMessage(itemId, USER, text, now);
  }

  /** Der Platz für die Antwort, noch ohne Text: So sieht man, dass die KI gerade arbeitet. */
  static ChatMessage pending(Long itemId, Instant now) {
    return new ChatMessage(itemId, ANSWER, null, now);
  }

  Long getId() {
    return messageId;
  }

  Long getItemId() {
    return itemId;
  }

  String getRole() {
    return role;
  }

  String getText() {
    return text;
  }

  Instant getAskedAt() {
    return askedAt;
  }

  boolean isFailed() {
    return failed;
  }

  /** Steht die Antwort noch aus? Dann fragt die Seite weiter nach. */
  boolean isWaiting() {
    return text == null && !failed;
  }

  void answered(String answer) {
    this.text = answer;
    this.failed = false;
  }

  /** Es hat nicht geklappt. Die Frage bleibt stehen, damit man es nochmal versuchen kann. */
  void gaveUp() {
    this.failed = true;
  }
}
