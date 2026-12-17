package de.realap.questlog.readlater;

import de.realap.questlog.hub.HubEntry;
import de.realap.questlog.hub.HubTile;
import org.springframework.stereotype.Component;

/** Read Later auf dem Hub, mit der Zahl der ungelesenen Einträge. */
@Component
class ReadLaterTile implements HubTile {

  private static final int ORDER = 20;
  private final ReadingList list;

  ReadLaterTile(ReadingList list) {
    this.list = list;
  }

  @Override
  public HubEntry current() {
    int open = Math.toIntExact(list.openCount());
    return new HubEntry(
        "Read Later",
        "book",
        ReadLaterRoutes.LIST,
        open,
        open == 0 ? "Alles gelesen" : "ungelesen",
        ORDER);
  }
}
