package de.realap.questlog.household;

import de.realap.questlog.hub.HubEntry;
import de.realap.questlog.hub.HubTile;
import org.springframework.stereotype.Component;

/** Der Haushalt auf dem Hub. */
@Component
class HouseholdTile implements HubTile {

  // Es gibt bisher genau eine Quest, die Wäsche. Sobald Quests gespeichert werden, wird gezählt.
  private static final int WAITING_QUESTS = 1;

  private static final int ORDER = 10;

  @Override
  public HubEntry current() {
    return new HubEntry(
        "Haushalt",
        "basket",
        HouseholdRoutes.OVERVIEW,
        WAITING_QUESTS,
        WAITING_QUESTS == 1 ? "Quest wartet" : "Quests warten",
        ORDER);
  }
}
