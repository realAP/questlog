package de.realap.questlog.readlater;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/** Wo ein Eintrag liegt, solange niemand sucht. */
enum Shelf {
  /** Ungelesen und nicht archiviert: die eigentliche Liste. */
  OPEN,
  /** Lange ungelesen und deshalb beiseitegelegt. */
  ARCHIVE,
  /** Abgehakt. Liegt zum Nachschlagen da, statt zu verschwinden. */
  READ;

  /** Wo der Eintrag stehen muss, damit er in dieser Ablage auftaucht. */
  Predicate rule(Root<ReadLaterItem> root, CriteriaBuilder criteria) {
    return switch (this) {
      case OPEN ->
          criteria.and(
              criteria.isNull(root.get("readAt")), criteria.isNull(root.get("archivedAt")));
      case ARCHIVE ->
          criteria.and(
              criteria.isNull(root.get("readAt")), criteria.isNotNull(root.get("archivedAt")));
      case READ -> criteria.isNotNull(root.get("readAt"));
    };
  }
}
