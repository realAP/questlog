package de.realap.questlog.readlater;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/** Die Tags. */
interface TagRepository extends JpaRepository<TagEntity, Long> {

  Optional<TagEntity> findByNameIgnoreCase(String name);

  /** Alle Tags mit ihren Einträgen, damit sich die Anzahl ohne weitere Abfragen zählen lässt. */
  @EntityGraph(attributePaths = "items")
  List<TagEntity> findAllBy();
}
