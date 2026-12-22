package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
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

/** Löschen aus dem Detail, mit „Rückgängig“. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class DeleteItemTest {

  private static final String LIST = "/read-later";
  private static final String URL = "https://blog.dev/queue";
  private static final String TITLE = "Queue zurück nach Postgres";
  private static final String TAG = "Postgres";

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private TagCatalog catalog;
  @Autowired private ReadLaterTestData data;

  private long itemId;
  private String item;
  private String delete;

  @BeforeEach
  void oneArticle() {
    data.clear();
    itemId = links.save(URL, TITLE, List.of(TAG)).item().getId();
    item = LIST + "/" + itemId;
    delete = item + "/loeschen";
  }

  @Test
  void detailOffersDelete() throws Exception {
    mvc.perform(get(item)).andExpect(content().string(containsString(delete)));
  }

  @Test
  void deleteHidesItemEverywhereAndOffersUndo() throws Exception {
    mvc.perform(post(delete).with(csrf()).param("tag", TAG))
        .andExpect(redirectedUrl(LIST + "?tag=" + TAG))
        .andExpect(flash().attributeExists("toast"));

    mvc.perform(get(LIST)).andExpect(content().string(not(containsString(TITLE))));
    mvc.perform(get(item)).andExpect(status().isNotFound());
    assertThat(catalog.usage()).allSatisfy(usage -> assertThat(usage.count()).isZero());
  }

  @Test
  void undoBringsItBackWithItsTags() throws Exception {
    mvc.perform(post(delete).with(csrf()));
    mvc.perform(post(item + "/wiederherstellen").with(csrf()).param("back", item))
        .andExpect(redirectedUrl(item));

    mvc.perform(get(LIST)).andExpect(content().string(containsString(TITLE)));
    assertThat(catalog.usage())
        .singleElement()
        .satisfies(usage -> assertThat(usage.count()).isOne());
  }

  @Test
  void undoOnlyGoesBackIntoReadLater() throws Exception {
    mvc.perform(post(delete).with(csrf()));
    mvc.perform(post(item + "/wiederherstellen").with(csrf()).param("back", "https://evil.example"))
        .andExpect(redirectedUrl(LIST));
  }

  @Test
  void savingTheSameLinkAfterDeleteStartsFresh() throws Exception {
    mvc.perform(post(delete).with(csrf()));
    long again = links.save(URL, "", List.of()).item().getId();

    assertThat(again).isNotEqualTo(itemId);
    mvc.perform(get(LIST))
        .andExpect(content().string(containsString("href=\"" + LIST + "/" + again + "\"")));
  }
}
