package de.realap.questlog.readlater;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
import org.springframework.transaction.support.TransactionTemplate;

/** Die Leseansicht: der herausgezogene Text, so wie er vorgelesen wird. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class ArticlePageTest {

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private TransactionTemplate transaction;
  @Autowired private ReadLaterTestData data;

  private long itemId;
  private String page;

  @BeforeEach
  void oneArticle() {
    data.clear();
    itemId =
        links
            .save("https://blog.dev/queue", "Queue zurück nach Postgres", List.of())
            .item()
            .getId();
    page = "/read-later/" + itemId + "/text";
  }

  @Test
  void showsTheParagraphsWithThePaywallNote() throws Exception {
    transaction.executeWithoutResult(tx ->
        items
            .findById(itemId)
            .orElseThrow()
            .storeText(
                TextStatus.PARTIAL,
                "Erster Absatz.\n\nZweiter Absatz mit mehr Wörtern.",
                "de",
                "Bezahlschranke nach dem Vorspann.",
                1));

    mvc.perform(get(page))
        .andExpect(content().string(containsString("<p>Erster Absatz.</p>")))
        .andExpect(content().string(containsString("<p>Zweiter Absatz mit mehr Wörtern.</p>")))
        .andExpect(content().string(containsString("Bezahlschranke nach dem Vorspann.")))
        .andExpect(content().string(containsString("7 Wörter.")));
  }

  @Test
  void withoutTextThereIsNoTextPage() throws Exception {
    mvc.perform(get(page)).andExpect(status().isNotFound());
  }
}
