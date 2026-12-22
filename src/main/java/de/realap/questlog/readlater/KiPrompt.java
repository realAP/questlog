package de.realap.questlog.readlater;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Eine eigene Fassung eines KI-Prompts. Ohne Zeile gilt der Prompt aus dem Container. */
@Entity
@Table(name = "ki_prompt")
class KiPrompt {

  @Id
  @Column(name = "name")
  private String name;

  @Column(name = "text")
  private String text;

  @Column(name = "changed_at")
  private Instant changedAt;

  protected KiPrompt() {
    // für JPA
  }

  KiPrompt(String name, String text, Instant changedAt) {
    this.name = name;
    this.text = text;
    this.changedAt = changedAt;
  }

  String getText() {
    return text;
  }

  Instant getChangedAt() {
    return changedAt;
  }

  void change(String newText, Instant now) {
    this.text = newText;
    this.changedAt = now;
  }
}
