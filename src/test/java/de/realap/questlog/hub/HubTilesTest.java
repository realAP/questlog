package de.realap.questlog.hub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Der Hub sammelt die Kacheln der Unter-Apps ein, ohne sie zu kennen. */
class HubTilesTest {

  private static HubTile tile(String title, int order) {
    return () ->
        new HubEntry(
            title, "basket", "/" + title.toLowerCase(Locale.ROOT), 3, title + " wartet", order);
  }

  @Test
  void collectsEveryTileInFixedOrder() {
    var hub = new HubTiles(List.of(tile("Zweite", 20), tile("Erste", 10)));

    assertThat(hub.entries()).extracting(HubEntry::title).containsExactly("Erste", "Zweite");
  }

  @Test
  void keepsTheLiveStatusOfEveryTile() {
    var hub = new HubTiles(List.of(tile("Haushalt", 10), tile("Lesen", 20)));

    assertThat(hub.entries())
        .extracting(HubEntry::status, HubEntry::count)
        .containsExactly(tuple("Haushalt wartet", 3), tuple("Lesen wartet", 3));
  }

  @Test
  void worksWithoutAnyTile() {
    assertThat(new HubTiles(List.of()).entries()).isEmpty();
  }
}
