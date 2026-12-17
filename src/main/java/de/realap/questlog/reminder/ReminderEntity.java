package de.realap.questlog.reminder;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Eine geplante Erinnerung. Je Name gibt es höchstens eine. */
// Eine Entität hält Daten; PMD sieht darin eine Data Class.
@SuppressWarnings("PMD.DataClass")
@Entity
@Table(name = "reminder")
class ReminderEntity {

  @Id private String name;

  @Column(name = "due_at")
  private Instant dueAt;

  private String title;

  private String body;

  private String url;

  protected ReminderEntity() {
    // für JPA
  }

  ReminderEntity(String name, Instant dueAt, String title, String body, String url) {
    this.name = name;
    set(dueAt, title, body, url);
  }

  final void set(Instant newDueAt, String newTitle, String newBody, String newUrl) {
    this.dueAt = newDueAt;
    this.title = newTitle;
    this.body = newBody;
    this.url = newUrl;
  }

  String getName() {
    return name;
  }

  String getTitle() {
    return title;
  }

  String getBody() {
    return body;
  }

  String getUrl() {
    return url;
  }
}
