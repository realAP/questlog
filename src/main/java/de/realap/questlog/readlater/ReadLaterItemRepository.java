package de.realap.questlog.readlater;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Die gespeicherten Links. */
interface ReadLaterItemRepository
    extends JpaRepository<ReadLaterItem, Long>, JpaSpecificationExecutor<ReadLaterItem> {

  Optional<ReadLaterItem> findByNormalizedUrl(String normalizedUrl);

  /** Lädt die Tags gleich mit, weil jede Listenzeile sie zeigt. */
  @Override
  @EntityGraph(attributePaths = "tags")
  List<ReadLaterItem> findAll(Specification<ReadLaterItem> spec, Sort sort);

  long countByReadAtIsNullAndArchivedAtIsNull();

  long countByReadAtIsNullAndArchivedAtIsNotNull();

  /** Legt lange Ungelesenes ins Archiv und sagt, wie viele es waren. */
  @Modifying(clearAutomatically = true)
  @Query(
      "update ReadLaterItem i set i.archivedAt = :now"
          + " where i.readAt is null and i.archivedAt is null and i.savedAt < :cutoff")
  int archiveSavedBefore(@Param("cutoff") Instant cutoff, @Param("now") Instant now);
}
