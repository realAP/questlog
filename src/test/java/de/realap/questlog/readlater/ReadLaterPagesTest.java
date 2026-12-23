package de.realap.questlog.readlater;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.realap.questlog.PostgresContainerConfig;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/** Liste, Archiv, Detail und die Seiten daneben, wie der Browser sie bekommt. */
// Eine Seite ist ein Fall; sie alle in einen Test zu pressen hilft niemandem beim Lesen.
@SuppressWarnings("PMD.TooManyMethods")
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class ReadLaterPagesTest {

  private static final String LIST = "/read-later";
  private static final String READ = "/gelesen";
  private static final String PROMPT = LIST + "/prompt";
  private static final String TALKS = LIST + "/gespraeche";
  private static final String TALK = "/reden";
  private static final String META = LIST + TALK;

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterTestData data;
  @Autowired private Prompts prompts;

  private String item;

  @BeforeEach
  void oneArticle() {
    data.clear();
    long itemId =
        links
            .save("https://blog.dev/queue", "Queue zurück nach Postgres", List.of("Postgres"))
            .item()
            .getId();
    item = LIST + "/" + itemId;
  }

  @Test
  void theQuestionLandsInTheTalkAndTheOverviewFindsItAgain() throws Exception {
    mvc.perform(get(TALKS))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Öffne einen und tippe auf")));

    mvc.perform(post(item + TALK).param("frage", "Lohnt sich das?").with(csrf()))
        .andExpect(redirectedUrl(item + TALK));

    mvc.perform(get(item + TALK))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Lohnt sich das?")))
        .andExpect(content().string(containsString("rl-bub rl-mine")));

    // Auf dem Handy führt nur die Übersicht zurück in ein altes Gespräch.
    mvc.perform(get(TALKS))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Queue zurück nach Postgres")))
        // Was im Vorschautext steht, hängt davon ab, wie weit der Hintergrund ist –
        // geprüft wird, dass das Gespräch überhaupt wiederzufinden ist.
        .andExpect(content().string(containsString("1 Gespräch")))
        .andExpect(content().string(containsString(item + TALK)));

    mvc.perform(post(item + TALK + "/loeschen").with(csrf())).andExpect(redirectedUrl(item));
    // Der Titel steht links weiter in der Liste – die Übersicht selbst ist wieder leer.
    mvc.perform(get(TALKS))
        .andExpect(content().string(containsString("Zu einzelnen Artikeln ist noch nichts")));
  }

  @Test
  void theMetaTalkKnowsTheWholeCollectionAndStandsOnItsOwn() throws Exception {
    mvc.perform(get(TALKS))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Über alles reden")));

    mvc.perform(get(META))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Was hängt zusammen?")))
        .andExpect(content().string(containsString("1 Artikel, davon 0 gelesen")));

    mvc.perform(post(META).param("frage", "Was wiederholt sich?").with(csrf()))
        .andExpect(redirectedUrl(META));
    mvc.perform(get(META)).andExpect(content().string(containsString("Was wiederholt sich?")));

    // Es hängt an keinem Artikel: Die Übersicht der Artikelgespräche bleibt leer.
    mvc.perform(get(TALKS))
        .andExpect(content().string(containsString("Zu einzelnen Artikeln ist noch nichts")));

    mvc.perform(post(META + "/loeschen").with(csrf())).andExpect(redirectedUrl(TALKS));
    mvc.perform(get(META)).andExpect(content().string(containsString("Noch nichts gefragt")));
  }

  @Test
  void listShowsWhatIsOpenAndLinksDetail() throws Exception {
    mvc.perform(get(LIST))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Queue zurück nach Postgres")))
        .andExpect(content().string(containsString("1 ungelesen")))
        .andExpect(content().string(containsString("Link einfügen")))
        .andExpect(content().string(containsString("class=\"rl-body\" href=\"" + item + "\"")))
        .andExpect(content().string(containsString("class=\"rl-arrow\" href=\"" + item + "\"")))
        .andExpect(content().string(containsString("data-read=\"false\"")))
        .andExpect(content().string(containsString(">heute</span>")))
        .andExpect(content().string(not(containsString("rl-loading"))));

    // Ohne Titel steht „wird geladen“ da; daran erkennt die Seite, dass sie nachfragen muss.
    links.save("https://blog.dev/frisch", "", List.of());

    mvc.perform(get(LIST)).andExpect(content().string(containsString("rl-loading")));
  }

  @Test
  void searchSaysWhenNothingFits() throws Exception {
    mvc.perform(get(LIST).param("q", "rust"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("0 Treffer in allen Einträgen")))
        .andExpect(content().string(containsString("Kein Titel passt zu „rust“.")));
  }

  @Test
  void tagFilterCountsInTheView() throws Exception {
    mvc.perform(get(LIST).param("tag", "postgres"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("1 von 1 ungelesen mit „Postgres“")));
  }

  @Test
  void detailOffersOpenAndRead() throws Exception {
    mvc.perform(get(item).param("q", "queue"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("href=\"https://blog.dev/queue\"")))
        .andExpect(content().string(containsString("Zusammenfassung kommt später.")))
        .andExpect(content().string(containsString(item + READ)));
  }

  @Test
  void unknownEntryIsNotFound() throws Exception {
    mvc.perform(get(LIST + "/999999")).andExpect(status().isNotFound());
  }

  @Test
  void savingFromTheSheetRedirectsWithToast() throws Exception {
    mvc.perform(post(LIST).with(csrf()).param("url", "blog.dev/neu").param("tags", "Architektur"))
        .andExpect(redirectedUrl(LIST))
        .andExpect(flash().attribute("toast", Toast.plain("Gespeichert")));
    mvc.perform(post(LIST).with(csrf()).param("url", "https://blog.dev/queue/"))
        .andExpect(
            flash().attribute("toast", Toast.show("Schon gespeichert, heute", "Ansehen", item)));
  }

  @Test
  void readingFromTheListAnswersWithoutPageAndUndoWorks() throws Exception {
    mvc.perform(post(item + READ).with(csrf()).header("HX-Request", "true"))
        .andExpect(status().isNoContent());
    mvc.perform(get(LIST)).andExpect(content().string(containsString("0 ungelesen")));

    mvc.perform(post(item + "/ungelesen").with(csrf()).header("HX-Request", "true"))
        .andExpect(status().isNoContent());
    mvc.perform(get(LIST)).andExpect(content().string(containsString("1 ungelesen")));
  }

  @Test
  void readingFromTheDetailGoesBackToTheListWithSearch() throws Exception {
    mvc.perform(post(item + READ).with(csrf()).param("q", "queue"))
        .andExpect(redirectedUrl("/read-later?q=queue"));
  }

  /** Archiv, Gelesen und das Menü sind eigene Seiten, ohne Einfügen-Knopf. */
  @Test
  void archiveReadShelfAndMenuAreTheirOwnPages() throws Exception {
    mvc.perform(get(LIST + "/archiv"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Im Archiv liegt nichts.")))
        .andExpect(content().string(not(containsString("Link einfügen"))));

    mvc.perform(post(item + READ).with(csrf())).andExpect(status().is3xxRedirection());

    mvc.perform(get(LIST + READ))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("1 gelesen")));
    mvc.perform(get(LIST + "/mehr"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Gelesen · 1")))
        .andExpect(content().string(containsString("Mappe für die KI")));
  }

  /** Der Prompt fürs Zusammenfassen: ansehen, ändern, zurücksetzen. */
  @Test
  void ownSummaryPromptIsKeptAndCanBeDropped() throws Exception {
    prompts.reset();
    mvc.perform(post(PROMPT).with(csrf()).param("text", "Ohne Platzhalter"))
        .andExpect(flash().attribute("note", containsString("{{TEXT}}")));

    mvc.perform(post(PROMPT).with(csrf()).param("text", "Fass kurz zusammen:\n{{TEXT}}"))
        .andExpect(status().is3xxRedirection());
    mvc.perform(get(PROMPT))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Fass kurz zusammen:")))
        .andExpect(content().string(containsString("Deine Fassung")));

    mvc.perform(post(PROMPT + "/standard").with(csrf())).andExpect(status().is3xxRedirection());
    mvc.perform(get(PROMPT))
        .andExpect(content().string(not(containsString("Fass kurz zusammen:"))));
  }
}
