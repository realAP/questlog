package de.realap.questlog.readlater;

import java.net.URI;
import java.time.Clock;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Speichern von außen: Apple-Kurzbefehl, Skripte. Antwortet sofort, der Titel kommt danach. */
@RestController
class ReadLaterApiController {

  private final SavedLinks links;
  private final Clock clock;

  ReadLaterApiController(SavedLinks links, Clock clock) {
    this.links = links;
    this.clock = clock;
  }

  /**
   * Was gespeichert werden soll.
   *
   * @param url die Adresse, auch ohne {@code https://}
   * @param title optional, sonst wird er nachgeladen
   */
  record SaveRequest(String url, String title) {}

  /**
   * Antwort, so knapp, dass ein Kurzbefehl {@code message} direkt anzeigen kann.
   *
   * @param itemId der Eintrag
   * @param created ob er neu ist
   * @param message Text für die Mitteilung
   */
  record SaveResponse(long itemId, boolean created, String message) {}

  record Problem(String message) {}

  @PostMapping(ApiSecurityConfig.API)
  ResponseEntity<SaveResponse> save(@RequestBody SaveRequest request) {
    var saved = links.save(request.url(), request.title(), List.of());
    long itemId = saved.item().getId();
    if (saved.created()) {
      return ResponseEntity.created(URI.create(ReadLaterRoutes.item(itemId)))
          .body(new SaveResponse(itemId, true, "Gespeichert"));
    }
    String when = TimeAgo.since(saved.item().getSavedAt(), clock);
    return ResponseEntity.ok(new SaveResponse(itemId, false, "Schon gespeichert, " + when));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<Problem> noLink(IllegalArgumentException error) {
    return ResponseEntity.badRequest()
        .body(new Problem("Das ist kein Link: " + error.getMessage()));
  }
}
