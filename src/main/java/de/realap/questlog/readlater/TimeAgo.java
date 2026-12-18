package de.realap.questlog.readlater;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Wie lange etwas her ist, so wie man es sagt: „heute“, „gestern“, „vor 2 Wochen“. */
final class TimeAgo {

  private static final int YESTERDAY = 1;
  private static final int WEEK = 7;
  private static final int TWO_WEEKS = 14;
  private static final int TWO_MONTHS = 60;
  private static final int MONTH = 30;

  private TimeAgo() {}

  static String since(Instant moment, Clock clock) {
    long days = days(moment, clock);
    if (days <= 0) {
      return "heute";
    }
    if (days == YESTERDAY) {
      return "gestern";
    }
    if (days < WEEK) {
      return "vor " + days + " Tagen";
    }
    if (days < TWO_WEEKS) {
      return "vor 1 Woche";
    }
    if (days < TWO_MONTHS) {
      return "vor " + days / WEEK + " Wochen";
    }
    return "vor " + days / MONTH + " Monaten";
  }

  /** Kurz für die Liste: „heute“, „3T“, „2W“, „4M“. */
  static String shortSince(Instant moment, Clock clock) {
    long days = days(moment, clock);
    if (days <= 0) {
      return "heute";
    }
    if (days < WEEK) {
      return days + "T";
    }
    if (days < TWO_MONTHS) {
      return days / WEEK + "W";
    }
    return days / MONTH + "M";
  }

  private static long days(Instant moment, Clock clock) {
    ZoneId zone = clock.getZone();
    return ChronoUnit.DAYS.between(
        LocalDate.ofInstant(moment, zone), LocalDate.ofInstant(clock.instant(), zone));
  }
}
