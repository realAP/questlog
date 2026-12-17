package de.realap.questlog.reminder;

import java.time.Instant;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Erinnerungen, die die Seite plant oder zurücknimmt. */
@RestController
class ReminderController {

  private static final Pattern NAME = Pattern.compile("[a-z0-9-]{1,40}");
  private static final int MAX_TEXT = 200;

  private final Reminders reminders;

  ReminderController(Reminders reminders) {
    this.reminders = reminders;
  }

  @PutMapping("/erinnerungen/{name}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void plan(@PathVariable String name, @RequestBody Plan plan) {
    if (!NAME.matcher(name).matches()
        || plan.dueAt() == null
        || !isText(plan.title())
        || !isText(plan.body())
        || plan.url() == null
        || !plan.url().startsWith("/")
        || plan.url().startsWith("//")) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
    reminders.plan(name, plan.dueAt(), plan.title(), plan.body(), plan.url());
  }

  @DeleteMapping("/erinnerungen/{name}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(@PathVariable String name) {
    reminders.cancel(name);
  }

  private static boolean isText(String value) {
    return value != null && !value.isBlank() && value.length() <= MAX_TEXT;
  }

  /**
   * Was die Seite für eine Erinnerung mitschickt.
   *
   * @param dueAt wann sie fällig ist
   * @param title fette erste Zeile
   * @param body Text darunter
   * @param url Adresse in Questlog, die das Antippen öffnet
   */
  record Plan(Instant dueAt, String title, String body, String url) {}
}
