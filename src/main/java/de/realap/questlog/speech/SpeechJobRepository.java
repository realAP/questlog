package de.realap.questlog.speech;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface SpeechJobRepository extends JpaRepository<SpeechJob, Long> {

  Optional<SpeechJob> findByFingerprint(String fingerprint);

  List<SpeechJob> findByStatusInAndNextAttemptAtLessThanEqualOrderByJobIdAsc(
      Collection<JobStatus> status, Instant now);

  List<SpeechJob> findByStatus(JobStatus status);

  /** Summe aller abgerechneten Zeichen: was das Vorlesen bisher gekostet hat. */
  @Query("select coalesce(sum(j.billedCharacters), 0) from SpeechJob j")
  long billedCharacters();
}
