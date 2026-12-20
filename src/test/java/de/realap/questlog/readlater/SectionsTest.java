package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Abschnitte aus ganzen Absätzen für die Übersetzung. */
class SectionsTest {

  @Test
  void shortTextIsOneSection() {
    assertThat(Sections.split("Eins.\n\nZwei.\n\n\nDrei."))
        .containsExactly("Eins.\n\nZwei.\n\nDrei.");
  }

  @Test
  void paragraphsAreNeverSplit() {
    String big = "x".repeat(Sections.LIMIT - 10);
    String small = "y".repeat(100);

    assertThat(Sections.split(big + "\n\n" + small + "\n\n" + small))
        .containsExactly(big, small + "\n\n" + small);
  }
}
