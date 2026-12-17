package de.realap.questlog.hub;

import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

/** Sammelt die Kacheln aller Unter-Apps und bringt sie in eine feste Reihenfolge. */
@Component
class HubTiles {

  private final List<HubTile> tiles;

  HubTiles(List<HubTile> tiles) {
    this.tiles = List.copyOf(tiles);
  }

  /** Alle Unter-Apps mit ihrem aktuellen Stand, sortiert nach Reihenfolge und dann nach Name. */
  List<HubEntry> entries() {
    return tiles.stream()
        .map(HubTile::current)
        .sorted(Comparator.comparingInt(HubEntry::order).thenComparing(HubEntry::title))
        .toList();
  }
}
