package de.realap.questlog.readlater;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import de.realap.questlog.PostgresContainerConfig;
import de.realap.questlog.speech.Speech;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Verbrauch: Bezahlt wird nur das Vorlesen, Claude läuft im Abo. Beides muss stimmen. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
@WithMockUser
class SpendingTest {

  @Autowired private MockMvc mvc;
  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository items;
  @Autowired private ReadLaterTestData data;

  @MockitoBean private Speech speech;

  @Test
  void addsUpWhatBothServicesCost() throws Exception {
    data.clear();
    when(speech.billedCharacters()).thenReturn(23_300L);
    when(speech.price(23_300L)).thenReturn(BigDecimal.valueOf(5.6));
    long itemId =
        links
            .save("https://blog.dev/queue", "Queue zurück nach Postgres", List.of())
            .item()
            .getId();
    ReadLaterItem item = items.findById(itemId).orElseThrow();
    item.spentOnKi(0.0214);
    items.save(item);

    mvc.perform(get(ReadLaterRoutes.SPENDING))
        // Bezahlt sind nur die 5,6 ct fürs Vorlesen; Claudes 0,0214 $ stehen daneben als
        // Listenpreis.
        .andExpect(content().string(containsString("5,6\u00a0ct bezahlt")))
        .andExpect(content().string(containsString("im Abo")))
        .andExpect(content().string(containsString("zu Listenpreisen 2,0\u00a0ct")))
        .andExpect(content().string(containsString("23.300 Zeichen bei MOSS")))
        .andExpect(content().string(containsString("Queue zurück nach Postgres")));
  }
}
