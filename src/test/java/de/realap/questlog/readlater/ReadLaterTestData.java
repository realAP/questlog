package de.realap.questlog.readlater;

import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.transaction.annotation.Transactional;

/** Leert Read Later vor jedem Test, damit Tests einander nicht sehen. */
@TestComponent
class ReadLaterTestData {

  @Autowired private ReadLaterItemRepository items;
  @Autowired private TagRepository tags;

  @Transactional
  void clear() {
    items.deleteAll();
    items.purgeDeletedBefore(Instant.parse("3000-01-01T00:00:00Z"));
    tags.deleteAll();
  }
}
