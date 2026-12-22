package de.realap.questlog.readlater;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** Die Beiträge eines Gesprächs, ältester zuerst. */
interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

  List<ChatMessage> findByItemIdOrderByAskedAtAscMessageIdAsc(long itemId);

  long countByItemId(long itemId);

  void deleteByItemId(long itemId);
}
