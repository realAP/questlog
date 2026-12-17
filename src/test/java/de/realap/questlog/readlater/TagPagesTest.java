package de.realap.questlog.readlater;

import static org.hamcrest.Matchers.containsString;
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

/** Tags am Eintrag, Tags verwalten und das Bookmarklet-Fenster. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class TagPagesTest {

  private static final String TAGS = "/read-later/tags";
  private static final String SHARE = "/read-later/teilen";
  private static final String POSTGRES = "Postgres";
  private static final String NAME = "name";
  private static final String SHARED = "https://blog.dev/geteilt";

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private TagCatalog catalog;
  @Autowired private ReadLaterTestData data;

  private long itemId;

  @BeforeEach
  void oneTaggedArticle() {
    data.clear();
    itemId = links.save("https://blog.dev/queue", "Queue", List.of(POSTGRES)).item().getId();
  }

  @Test
  void tagsCanBeAddedAndRemovedOnAnEntry() throws Exception {
    String item = "/read-later/" + itemId + "/tags";
    mvc.perform(post(item).with(csrf()).param(NAME, "architektur"))
        .andExpect(content().json("[\"architektur\",\"Postgres\"]"));
    mvc.perform(post(item + "/entfernen").with(csrf()).param(NAME, POSTGRES))
        .andExpect(content().json("[\"architektur\"]"));
  }

  @Test
  void tagPageListsTagsAndRenameKeepsTheFilter() throws Exception {
    mvc.perform(get(TAGS))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Tags verwalten")))
        .andExpect(content().string(containsString("„Postgres“ löschen?")));

    long tagId = catalog.usage().getFirst().tagId();
    mvc.perform(
            post(TAGS + "/" + tagId + "/umbenennen")
                .with(csrf())
                .param(NAME, "Datenbanken")
                .param("old", POSTGRES)
                .param("tag", POSTGRES))
        .andExpect(redirectedUrl(TAGS + "?tag=Datenbanken"));
  }

  @Test
  void deletingTagDropsTheFilterAndUndoBringsItBack() throws Exception {
    long tagId = catalog.usage().getFirst().tagId();
    mvc.perform(post(TAGS + "/" + tagId + "/loeschen").with(csrf()).param("tag", POSTGRES))
        .andExpect(redirectedUrl(TAGS))
        .andExpect(flash().attributeExists("toast"));

    mvc.perform(
            post(TAGS + "/wiederherstellen")
                .with(csrf())
                .param(NAME, POSTGRES)
                .param("items", String.valueOf(itemId)))
        .andExpect(redirectedUrl(TAGS));
    mvc.perform(get("/read-later").param("tag", POSTGRES))
        .andExpect(content().string(containsString("1 von 1 ungelesen")));
  }

  @Test
  void bookmarkletWindowExplainsSetupWithoutLink() throws Exception {
    mvc.perform(get(SHARE))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Teilen einrichten")));
  }

  @Test
  void bookmarkletWindowSavesTheSharedPage() throws Exception {
    mvc.perform(get(SHARE).param("url", SHARED).param("title", "Geteilt"))
        .andExpect(content().string(containsString("Wird gespeichert")));
    mvc.perform(post(SHARE).with(csrf()).param("url", SHARED).param("title", "Geteilt"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Gespeichert")));
    mvc.perform(get("/read-later").param("q", "geteilt"))
        .andExpect(content().string(containsString("1 Treffer")));
  }
}
