package de.realap.questlog.readlater;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Die Fassungen zum Vorlesen. */
interface ListeningVersionRepository extends JpaRepository<ListeningVersion, Long> {

  Optional<ListeningVersion> findByItemIdAndKind(long itemId, VersionKind kind);

  /** Alle Fassungen eines Eintrags, die zuletzt gewählte zuerst. */
  List<ListeningVersion> findByItemIdOrderByChosenAtDesc(long itemId);

  /** Die nächste Fassung, die übersetzt werden will. */
  Optional<ListeningVersion> findFirstByStatusOrderByVersionIdAsc(VersionStatus status);
}
