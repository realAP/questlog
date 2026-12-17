package de.realap.questlog.reminder;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Die geplanten Erinnerungen. */
interface ReminderRepository extends JpaRepository<ReminderEntity, String> {

  List<ReminderEntity> findByDueAtLessThanEqual(Instant moment);
}
