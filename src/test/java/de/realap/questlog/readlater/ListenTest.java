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
import java.nio.file.Path;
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
import org.springframework.transaction.support.TransactionTemplate;

/** Vorlesen im Detail: Kachel je Zustand, Anstoßen, Audio und gemerkte Position. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class ListenTest {

  private static final String ARTICLE = "Erster Absatz.\n\nZweiter Absatz mit mehr Wörtern.";
  private static final long JOB_ID = 41L;

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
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
  }

  @Test
  void waitsForTheTextAndPolls() throws Exception {
    mvc.perform(get(detail))
        .andExpect(content().string(containsString("wartet auf den Text")))
        .andExpect(content().string(containsString("hx-trigger=\"every 4s\"")));
  }

  @Test
  void startsReadingAloudFromTheStoredText() throws Exception {
    giveText(TextStatus.COMPLETE, "en", null);
    when(speech.request(ARTICLE, Language.ENGLISH)).thenReturn(JOB_ID);
    when(speech.job(JOB_ID)).thenReturn(Optional.of(jobIn(JobStatus.QUEUED, null)));

    mvc.perform(get(detail))
        .andExpect(content().string(containsString("erst erzeugen")))
        .andExpect(content().string(not(containsString("every 4s"))));
    mvc.perform(post(detail + "/vorlesen").header("HX-Request", "true").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Audio erzeugen")))
        .andExpect(content().string(containsString("every 4s")));

    assertThat(items.findById(itemId).orElseThrow().getSpeechJobId()).isEqualTo(JOB_ID);
  }

  @Test
  void otherLanguagesAreNotSent() throws Exception {
    giveText(TextStatus.COMPLETE, "fr", null);

    mvc.perform(post(detail + "/vorlesen").header("HX-Request", "true").with(csrf()))
        .andExpect(content().string(containsString("nur Deutsch und Englisch")));
    assertThat(items.findById(itemId).orElseThrow().getSpeechJobId()).isNull();
  }

  @Test
  void readyShowsTheLengthAndRemembersThePosition() throws Exception {
    giveText(TextStatus.COMPLETE, "de", null);
    started();
    when(speech.job(JOB_ID)).thenReturn(Optional.of(jobIn(JobStatus.READY, 940)));

    mvc.perform(get(detail))
        .andExpect(content().string(containsString(">15:40</small>")))
        .andExpect(content().string(containsString("class=\"rl-dock\"")));
    mvc.perform(post(detail + "/position").param("seconds", "130").with(csrf()))
        .andExpect(status().isNoContent());
    mvc.perform(get(detail)).andExpect(content().string(containsString(">noch 13:30</small>")));
  }

  @Test
  void servesTheAudioInRanges() throws Exception {
    giveText(TextStatus.COMPLETE, "de", null);
    started();
    Path file = Files.createTempFile("audio", ".mp3");
    Files.write(file, new byte[] {1, 2, 3, 4, 5, 6, 7, 8});
    when(speech.audio(JOB_ID)).thenReturn(Optional.of(file));

    mvc.perform(get(detail + "/audio").header("Range", "bytes=2-4"))
        .andExpect(status().isPartialContent())
        .andExpect(header().string("Content-Type", "audio/mpeg"))
        .andExpect(header().string("Content-Range", "bytes 2-4/8"));
  }

  @Test
  void failedJobsCanBeStartedAgain() throws Exception {
    giveText(TextStatus.COMPLETE, "de", null);
    started();
    when(speech.job(JOB_ID)).thenReturn(Optional.of(jobIn(JobStatus.FAILED, null)));

    mvc.perform(get(detail))
        .andExpect(content().string(containsString("nochmal versuchen")))
        .andExpect(
            content().string(containsString("hx-post=\"/read-later/" + itemId + "/vorlesen\"")));
  }

  private void giveText(TextStatus status, String language, String note) {
    transaction.executeWithoutResult(
        tx -> items.findById(itemId).orElseThrow().storeText(status, ARTICLE, language, note, 1));
  }

  private void started() {
    transaction.executeWithoutResult(
        tx -> items.findById(itemId).orElseThrow().startSpeech(JOB_ID));
  }

  private static Speech.Job jobIn(JobStatus status, Integer seconds) {
    return new Speech.Job(JOB_ID, status, null, null, seconds);
  }
}
