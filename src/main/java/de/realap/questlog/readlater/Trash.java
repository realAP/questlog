package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Löschen mit „Rückgängig“: Ein gelöschter Eintrag verschwindet sofort aus allen Ansichten, bleibt
 * aber bis zur nächsten Nacht stehen, damit er sich zurückholen lässt.
 */
@Service
class Trash {

  private static final Duration KEEP = Duration.ofDays(1);

  private final ReadLaterItemRepository repository;
  private final Clock clock;

  Trash(ReadLaterItemRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Transactional
  void delete(long itemId) {
    repository
        .findById(itemId)
        .orElseThrow(() -> new NotFound("Eintrag " + itemId))
        .delete(Instant.now(clock));
  }

  @Transactional
  void restore(long itemId) {
    repository.restore(itemId);
  }

  /** Entfernt endgültig, was seit mindestens einem Tag gelöscht ist. */
  @Scheduled(cron = "0 20 3 * * *")
  @Transactional
  void empty() {
    repository.purgeDeletedBefore(Instant.now(clock).minus(KEEP));
  }
}
