package de.realap.questlog.readlater;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Die Beiträge eines Gesprächs, ältester zuerst. */
interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

  List<ChatMessage> findByItemIdOrderByAskedAtAscMessageIdAsc(long itemId);

  /** Das übergeordnete Gespräch: dieselbe Tabelle, nur ohne Artikel. */
  List<ChatMessage> findByItemIdIsNullOrderByAskedAtAscMessageIdAsc();

  long countByItemId(long itemId);

  long countByItemIdIsNull();

  void deleteByItemId(long itemId);

  void deleteByItemIdIsNull();

  /**
   * Die jüngsten Beiträge über alle Artikel, zum Bauen der Übersicht. Der Deckel hält die Abfrage
   * klein; wer mehr Gespräche hat, als hier hineinpassen, findet die alten über den Artikel.
   */
  List<ChatMessage> findTop300ByItemIdIsNotNullOrderByAskedAtDescMessageIdDesc();

  /** Über wie viele Artikel geredet wurde – der Zähler an der Sprechblase. */
  @Query("select count(distinct m.itemId) from ChatMessage m where m.itemId is not null")
  long countTalks();
}
