package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.realap.questlog.PostgresContainerConfig;
import de.realap.questlog.speech.JobStatus;
import de.realap.questlog.speech.Language;
import de.realap.questlog.speech.Speech;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

/** Vorlesen: Kachel je Zustand, Wahl der Fassung, Audio mit Range, gemerkte Position je Fassung. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
// Ein Ablauf von der Wahl bis zum fertigen Audio; die Tests teilen Aufbau und Helfer.
@SuppressWarnings("PMD.TooManyMethods")
class ListenTest {

  private static final String ARTICLE = "Erster Absatz.\n\nZweiter Absatz mit mehr Wörtern.";
  private static final long JOB_ID = 41L;

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private ListeningVersionRepository versions;
  @Autowired private TransactionTemplate transaction;
  @Autowired private ReadLaterTestData data;
  @MockitoBean private Speech speech;

  private long itemId;
  private String detail;

  @BeforeEach
  void oneArticle() {
    data.clear();
    itemId =
        links
            .save("https://blog.dev/queue", "Queue zurück nach Postgres", List.of())
            .item()
            .getId();
    detail = "/read-later/" + itemId;
    when(speech.enabled()).thenReturn(true);
    when(speech.price(org.mockito.ArgumentMatchers.anyLong()))
        .thenReturn(java.math.BigDecimal.valueOf(3.4));
  }

  @Test
  void waitsForTheTextAndPolls() throws Exception {
    mvc.perform(get(detail))
        .andExpect(content().string(containsString("wartet auf den Text")))
        .andExpect(content().string(containsString("hx-trigger=\"every 4s\"")));
  }

  @Test
  void germanArticlesStartRightAway() throws Exception {
    giveText("de");
    when(speech.request(ARTICLE, Language.GERMAN)).thenReturn(JOB_ID);
    when(speech.job(JOB_ID))
        .thenReturn(Optional.of(new Speech.Job(JOB_ID, JobStatus.QUEUED, null, null, null)));

    mvc.perform(get(detail))
        .andExpect(content().string(containsString("erst erzeugen")))
        .andExpect(content().string(not(containsString("data-sheet=\"voice\""))));
    vorlesen(null)
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Audio erzeugen")))
        .andExpect(content().string(containsString("every 4s")));

    assertThat(
            versions
                .findByItemIdAndKind(itemId, VersionKind.ORIGINAL)
                .orElseThrow()
                .getSpeechJobId())
        .isEqualTo(JOB_ID);
  }

  @Test
  void englishArticlesAskFirst() throws Exception {
    giveText("en");

    mvc.perform(get(detail))
        .andExpect(content().string(containsString("@click=\"$store.listen.ask = true\"")))
        .andExpect(content().string(containsString(">Auf Deutsch</button>")))
        .andExpect(content().string(containsString(">Im Original (Englisch)</button>")));
    vorlesen(null).andExpect(content().string(containsString("erst erzeugen")));
    assertThat(versions.findByItemIdOrderByChosenAtDesc(itemId)).isEmpty();
  }

  @Test
  void originalOfAnEnglishArticleIsReadInEnglish() throws Exception {
    giveText("en");
    when(speech.request(ARTICLE, Language.ENGLISH)).thenReturn(JOB_ID);
    when(speech.job(JOB_ID))
        .thenReturn(Optional.of(new Speech.Job(JOB_ID, JobStatus.QUEUED, null, null, null)));

    vorlesen(VersionKind.ORIGINAL).andExpect(content().string(containsString("Audio erzeugen")));
    assertThat(
            versions
                .findByItemIdAndKind(itemId, VersionKind.ORIGINAL)
                .orElseThrow()
                .getSpeechJobId())
        .isEqualTo(JOB_ID);
  }

  @Test
  void germanOfAnEnglishArticleIsTranslatedFirst() throws Exception {
    giveText("en");

    vorlesen(VersionKind.GERMAN)
        .andExpect(content().string(containsString(">Übersetzen</small>")))
        .andExpect(content().string(containsString("every 4s")))
        .andExpect(content().string(containsString("hx-swap-oob=\"true\"")));
    assertThat(versions.findByItemIdAndKind(itemId, VersionKind.GERMAN).orElseThrow().getStatus())
        .isEqualTo(VersionStatus.TRANSLATING);
  }

  @Test
  void otherLanguagesCanOnlyBeTranslated() throws Exception {
    giveText("fr");

    mvc.perform(get(detail))
        .andExpect(content().string(containsString(">Auf Deutsch</button>")))
        .andExpect(content().string(not(containsString("Im Original"))));
    vorlesen(VersionKind.ORIGINAL);
    assertThat(versions.findByItemIdOrderByChosenAtDesc(itemId)).isEmpty();
  }

  @Test
  void readyShowsTheLengthAndRemembersThePositionPerVersion() throws Exception {
    giveText("en");
    started();
    when(speech.job(JOB_ID)).thenReturn(Optional.of(jobIn(JobStatus.READY, 940)));

    mvc.perform(get(detail))
        .andExpect(content().string(containsString(">15:40</small>")))
        .andExpect(content().string(containsString("class=\"rl-dock\"")))
        .andExpect(content().string(containsString("data-kind=\"GERMAN\"")))
        .andExpect(content().string(containsString("class=\"rl-new\"")))
        .andExpect(content().string(containsString("class=\"rl-on\"")));
    mvc.perform(
            post(detail + "/position")
                .param("seconds", "130")
                .param("fassung", "ORIGINAL")
                .with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get(detail)).andExpect(content().string(containsString(">noch 13:30</small>")));
  }

  /** Der Player gehört der Seite, nicht dem Detail: Nur so läuft er beim Artikelwechsel weiter. */
  @Test
  void everyPageCarriesThePlayerBar() throws Exception {
    giveText("de");

    for (String url : new String[] {"/read-later", detail}) {
      mvc.perform(get(url))
          .andExpect(content().string(containsString("class=\"rl-mini\"")))
          .andExpect(content().string(containsString("hx-boost=\"true\"")));
    }
  }

  @Test
  void servesTheAudioInRanges() throws Exception {
    giveText("de");
    started();
    var file = Files.createTempFile("audio", ".mp3");
    Files.write(file, new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
    when(speech.audio(JOB_ID)).thenReturn(Optional.of(file));

    mvc.perform(get(detail + "/audio").param("fassung", "ORIGINAL").header("Range", "bytes=2-4"))
        .andExpect(status().isPartialContent())
        .andExpect(header().string("Content-Type", "audio/mpeg"))
        .andExpect(header().string("Content-Range", "bytes 2-4/8"));
  }

  @Test
  void failedJobsCanBeStartedAgain() throws Exception {
    giveText("de");
    started();
    when(speech.job(JOB_ID)).thenReturn(Optional.of(jobIn(JobStatus.FAILED, null)));
    when(speech.request(ARTICLE, Language.GERMAN)).thenReturn(JOB_ID + 1);

    mvc.perform(get(detail))
        .andExpect(content().string(containsString("nochmal versuchen")))
        .andExpect(
            content()
                .string(
                    containsString(
                        "hx-post=\"/read-later/" + itemId + "/vorlesen?fassung=ORIGINAL\"")));
    vorlesen(VersionKind.ORIGINAL);
    assertThat(version(VersionKind.ORIGINAL).getSpeechJobId()).isEqualTo(JOB_ID + 1);
  }

  private void started() {
    versions.save(ListeningVersion.original(itemId, JOB_ID, Instant.now()));
  }

  private ListeningVersion version(VersionKind kind) {
    return versions.findByItemIdAndKind(itemId, kind).orElseThrow();
  }

  private static Speech.Job jobIn(JobStatus status, Integer seconds) {
    return new Speech.Job(JOB_ID, status, null, null, seconds);
  }

  @SuppressWarnings("PMD.SignatureDeclareThrowsException") // wie MockMvc.perform
  private ResultActions vorlesen(VersionKind kind) throws Exception {
    var request = post(detail + "/vorlesen").header("HX-Request", "true").with(csrf());
    if (kind != null) {
      request.param("fassung", kind.name());
    }
    return mvc.perform(request);
  }

  private void giveText(String language) {
    transaction.executeWithoutResult(tx ->
        items
            .findById(itemId)
            .orElseThrow()
            .storeText(TextStatus.COMPLETE, ARTICLE, language, null, 1));
  }
}
