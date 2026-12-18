package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TimeAgoTest {

  private final Clock clock =
      Clock.fixed(Instant.parse("2026-12-18T12:00:00Z"), ZoneId.of("Europe/Berlin"));

  @ParameterizedTest
  @CsvSource({
    "0, heute, heute",
    "1, 1T, gestern",
    "6, 6T, vor 6 Tagen",
    "7, 1W, vor 1 Woche",
    "20, 2W, vor 2 Wochen",
    "59, 8W, vor 8 Wochen",
    "90, 3M, vor 3 Monaten"
  })
  void sayItShortForTheListAndLongForTheDetail(int days, String brief, String spoken) {
    Instant saved = clock.instant().minus(Duration.ofDays(days));
    assertThat(TimeAgo.shortSince(saved, clock)).isEqualTo(brief);
    assertThat(TimeAgo.since(saved, clock)).isEqualTo(spoken);
  }
}
