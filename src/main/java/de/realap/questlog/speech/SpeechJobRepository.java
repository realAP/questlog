package de.realap.questlog.speech;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface SpeechJobRepository extends JpaRepository<SpeechJob, Long> {

  Optional<SpeechJob> findByFingerprint(String fingerprint);

  List<SpeechJob> findByStatusInAndNextAttemptAtLessThanEqualOrderByJobIdAsc(
      Collection<JobStatus> status, Instant now);

  List<SpeechJob> findByStatus(JobStatus status);
}
