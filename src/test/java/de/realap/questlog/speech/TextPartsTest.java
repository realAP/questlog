package de.realap.questlog.speech;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Lange Artikel werden gestückelt: kein Stück zu lang, und kein Wort geht verloren. */
class TextPartsTest {

  @Test
  void shortTextStaysInOnePiece() {
    assertThat(TextParts.split("Guten Abend.", 8000)).containsExactly("Guten Abend.");
  }

  @Test
  void cutsBetweenParagraphs() {
    String text = "Erster Absatz mit Text.\n\nZweiter Absatz mit Text.";

    assertThat(TextParts.split(text, 30))
        .containsExactly("Erster Absatz mit Text.", "Zweiter Absatz mit Text.");
  }

  @Test
  void cutsBetweenSentencesWhenThereIsNoParagraph() {
    String text = "Erster Satz hier. Zweiter Satz hier. Dritter Satz hier.";

    assertThat(TextParts.split(text, 25))
        .containsExactly("Erster Satz hier.", "Zweiter Satz hier.", "Dritter Satz hier.");
  }

  @Test
  void longArticleKeepsEveryWordAndNoPieceIsTooLong() {
    String paragraph = "Ein Satz mit etlichen Wörtern darin. ".repeat(40);
    String text = (paragraph + "\n\n").repeat(25);

    List<String> parts = TextParts.split(text, 8000);

    assertThat(parts).hasSizeGreaterThan(4);
    assertThat(parts).allSatisfy(part -> assertThat(part.length()).isLessThanOrEqualTo(8000));
    assertThat(String.join(" ", parts).replaceAll("\\s+", " ").strip())
        .isEqualTo(text.replaceAll("\\s+", " ").strip());
  }

  @Test
  void breaksInsideWordsOnlyWhenThereIsNoOtherPlace() {
    assertThat(TextParts.split("Donaudampfschifffahrt", 10))
        .containsExactly("Donaudampf", "schifffahr", "t");
  }
}
