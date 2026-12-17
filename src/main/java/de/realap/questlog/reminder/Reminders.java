package de.realap.questlog.reminder;

import de.realap.questlog.push.PushMessage;
import de.realap.questlog.push.PushSender;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Geplante Erinnerungen. Sie liegen in der Datenbank, damit sie einen Neustart überstehen, und
 * gehen als Benachrichtigung hinaus, sobald sie fällig sind.
 */
@Component
class Reminders {

  private final ReminderRepository repository;
  private final PushSender push;

  Reminders(ReminderRepository repository, PushSender push) {
    this.repository = repository;
    this.push = push;
  }

  @Transactional
  void plan(String name, Instant dueAt, String title, String body, String url) {
    repository
        .findById(name)
        .ifPresentOrElse(
            existing -> existing.set(dueAt, title, body, url),
            () -> repository.save(new ReminderEntity(name, dueAt, title, body, url)));
  }

  @Transactional
  void cancel(String name) {
    repository.deleteById(name);
  }

  /** Schaut alle zehn Sekunden nach fälligen Erinnerungen. */
  @Scheduled(fixedDelay = 10_000)
  @Transactional
  void sendDue() {
    if (!push.enabled()) {
      return;
    }
    repository.findByDueAtLessThanEqual(Instant.now()).forEach(this::sendAndForget);
  }

  private void sendAndForget(ReminderEntity reminder) {
    push.sendToAllDevices(
        new PushMessage(
            reminder.getTitle(), reminder.getBody(), reminder.getUrl(), reminder.getName()));
    repository.delete(reminder);
  }
}
