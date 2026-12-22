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
// Eine Liste mit vielen Fragen: offen, Archiv, Suche, Tags, Text, Kosten.
@SuppressWarnings("PMD.TooManyMethods")
interface ReadLaterItemRepository
    extends JpaRepository<ReadLaterItem, Long>, JpaSpecificationExecutor<ReadLaterItem> {

  Optional<ReadLaterItem> findByNormalizedUrl(String normalizedUrl);

  /**
   * Holt einen gelöschten Eintrag zurück. Nativ, weil JPA gelöschte Einträge nicht sieht.
   *
   * @return 1, wenn es ihn noch gab, sonst 0
   */
  @Modifying(clearAutomatically = true)
  @Query(
      value = "update read_later_item set deleted_at = null where id = :itemId",
      nativeQuery = true)
  int restore(@Param("itemId") long itemId);

  /** Entfernt gelöschte Einträge endgültig, die vor dem Stichtag gelöscht wurden. */
  @Modifying(clearAutomatically = true)
  @Query(value = "delete from read_later_item where deleted_at < :cutoff", nativeQuery = true)
  int purgeDeletedBefore(@Param("cutoff") Instant cutoff);

  /** Macht Platz, wenn ein gelöschter Link neu gespeichert wird. */
  @Modifying(clearAutomatically = true)
  @Query(
      value =
          "delete from read_later_item"
              + " where normalized_url = :normalizedUrl and deleted_at is not null",
      nativeQuery = true)
  int purgeDeleted(@Param("normalizedUrl") String normalizedUrl);

  /** Lädt die Tags gleich mit, weil jede Listenzeile sie zeigt. */
  @Override
  @EntityGraph(attributePaths = "tags")
  List<ReadLaterItem> findAll(Specification<ReadLaterItem> spec, Sort sort);

  long countByReadAtIsNullAndArchivedAtIsNull();

  long countByReadAtIsNullAndArchivedAtIsNotNull();

  long countByReadAtIsNotNull();

  /** Legt lange Ungelesenes ins Archiv und sagt, wie viele es waren. */
  @Modifying(clearAutomatically = true)
  @Query(
      "update ReadLaterItem i set i.archivedAt = :now"
          + " where i.readAt is null and i.archivedAt is null and i.savedAt < :cutoff")
  int archiveSavedBefore(@Param("cutoff") Instant cutoff, @Param("now") Instant now);

  /** Der neueste offene Eintrag ohne Artikeltext, gespeichert vor {@code before}. */
  @Query(
      value =
          """
          select * from read_later_item
          where text_status is null and deleted_at is null
            and read_at is null and archived_at is null and saved_at < :before
          order by saved_at desc
          limit 1
          """,
      nativeQuery = true)
  Optional<ReadLaterItem> nextWithoutText(@Param("before") Instant before);

  /** Der älteste Eintrag, in den jemand Text eingefügt hat und der noch geputzt werden muss. */
  Optional<ReadLaterItem> findFirstByPastedTextIsNotNullAndDeletedAtIsNullOrderByItemIdAsc();

  /** Was Claude bisher für alle Einträge gekostet hat, in Mikro-Dollar. */
  @Query("select coalesce(sum(i.kiCostMicros), 0) from ReadLaterItem i where i.deletedAt is null")
  long kiCostMicros();

  /** Die teuersten Einträge zuerst; billiger als ein Cent interessiert niemanden. */
  List<ReadLaterItem> findTop20ByDeletedAtIsNullAndKiCostMicrosGreaterThanOrderByKiCostMicrosDesc(
      long micros);

  /** Der neueste Eintrag mit Text, aber ohne Kurzfassung, der noch Versuche übrig hat. */
  @Query(
      value =
          """
          select * from read_later_item
          where summary is null and content_snapshot is not null and deleted_at is null
            and summary_attempts < :attempts
          order by saved_at desc
          limit 1
          """,
      nativeQuery = true)
  Optional<ReadLaterItem> nextWithoutSummary(@Param("attempts") int attempts);

  /** Alles, was nicht gelöscht ist, das Neueste zuerst: für den Export an eine KI. */
  List<ReadLaterItem> findByDeletedAtIsNullOrderBySavedAtDesc();
}
