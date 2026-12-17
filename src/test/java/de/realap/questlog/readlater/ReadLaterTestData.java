package de.realap.questlog.readlater;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;

/** Leert Read Later vor jedem Test, damit Tests einander nicht sehen. */
@TestComponent
class ReadLaterTestData {

  @Autowired private ReadLaterItemRepository items;
  @Autowired private TagRepository tags;

  void clear() {
    items.deleteAll();
    tags.deleteAll();
  }
}
