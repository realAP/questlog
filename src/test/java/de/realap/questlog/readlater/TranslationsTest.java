package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.realap.questlog.PostgresContainerConfig;
import de.realap.questlog.speech.Language;
import de.realap.questlog.speech.Speech;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** Übersetzen Abschnitt für Abschnitt, danach Vorlesen auf Deutsch (#91). */
@SpringBootTest
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class TranslationsTest {

  private static final long JOB_ID = 77L;
  private static final KiProperties KI_SETTINGS =
      new KiProperties("http://ki", Duration.ofMinutes(5), Duration.ofMinutes(1), 3);

  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private ListeningVersionRepository versions;
  @Autowired private TransactionTemplate transaction;
  @Autowired private ReadLaterTestData data;
  @MockitoBean private Speech speech;

  private final List<String> asked = new ArrayList<>();
  private long itemId;
  private String first;
  private String second;

  @BeforeEach
  void englishArticleInTwoSections() {
    data.clear();
    asked.clear();
    itemId = links.save("https://blog.dev/long", "Long read", List.of()).item().getId();
    first = "a".repeat(4000);
    second = "b".repeat(4000);
    transaction.executeWithoutResult(tx ->
        items
            .findById(itemId)
            .orElseThrow()
            .storeText(TextStatus.COMPLETE, first + "\n\n" + second, "en", null, 2));
    versions.save(ListeningVersion.german(itemId, 2, Instant.now()));
  }

  @Test
  void translatesSectionBySectionThenReadsAloud() {
    when(speech.request("DE " + first + "\n\nDE " + second, Language.GERMAN)).thenReturn(JOB_ID);
    Translations translations =
        translations(text -> {
          asked.add(text);
          return new Translator.Translated("DE " + text, 0.01);
        });

    assertThat(translations.next()).isTrue();
    assertThat(german().getSectionsDone()).isEqualTo(1);
    assertThat(german().getStatus()).isEqualTo(VersionStatus.TRANSLATING);

    assertThat(translations.next()).isTrue();
    assertThat(asked).containsExactly(first, second);
    assertThat(german().getStatus()).isEqualTo(VersionStatus.READY);
    assertThat(german().getSpeechJobId()).isEqualTo(JOB_ID);
    assertThat(translations.next()).isFalse();
  }

  @Test
  void waitsWhileTheContainerIsAway() {
    Translations translations =
        translations(text -> {
          throw new ArticleSource.Unavailable("weg", null);
        });

    assertThat(translations.next()).isFalse();
    assertThat(german().getStatus()).isEqualTo(VersionStatus.TRANSLATING);
    assertThat(german().getSectionsDone()).isZero();
  }

  @Test
  void givesUpAfterThreeFailuresAndCanBeRestarted() {
    Translations translations =
        translations(text -> {
          throw new Translator.Failed("kaputt", null);
        });

    translations.next();
    translations.next();
    translations.next();
    assertThat(german().getStatus()).isEqualTo(VersionStatus.FAILED);

    transaction.executeWithoutResult(tx -> german().retryTranslation());
    assertThat(german().getStatus()).isEqualTo(VersionStatus.TRANSLATING);
  }

  private Translations translations(Translator translator) {
    return new Translations(versions, items, translator, speech, KI_SETTINGS, transaction);
  }

  private ListeningVersion german() {
    return versions.findByItemIdAndKind(itemId, VersionKind.GERMAN).orElseThrow();
  }
}
