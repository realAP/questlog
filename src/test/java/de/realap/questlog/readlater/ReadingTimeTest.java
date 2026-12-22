package de.realap.questlog.readlater;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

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

/** Die Lesezeit in Zeile und Detail (#92, Entwurf 25). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class ReadingTimeTest {

  private static final String LIST = "/read-later";

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private TransactionTemplate transaction;
  @Autowired private ReadLaterTestData data;

  private String item;

  @BeforeEach
  void oneArticle() {
    data.clear();
    long itemId =
        links
            .save("https://blog.dev/queue", "Queue zurück nach Postgres", List.of())
            .item()
            .getId();
    item = LIST + "/" + itemId;
  }

  @Test
  void readingTimeShowsInTheRowAndTheDetail() throws Exception {
    mvc.perform(get(LIST)).andExpect(content().string(containsString(">Lesezeit kommt</span>")));

    long itemId = Long.parseLong(item.substring(item.lastIndexOf('/') + 1));
    transaction.executeWithoutResult(tx ->
        items
            .findById(itemId)
            .orElseThrow()
            .storeText(TextStatus.COMPLETE, "Text", "de", null, 14));

    mvc.perform(get(LIST))
        .andExpect(content().string(containsString(">14 Min</span>")))
        .andExpect(content().string(not(containsString("Lesezeit kommt"))));
    mvc.perform(get(item))
        .andExpect(content().string(containsString("Artikel · blog.dev · heute · 14 Min")));
  }
}
