package de.realap.questlog.hub;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.realap.questlog.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/** Der Einstieg vom Homescreen zeigt die Unter-Apps. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@WithMockUser
class HubPageTest {

  @Autowired private MockMvc mvc;

  @Test
  void hubLeadsIntoTheHousehold() throws Exception {
    mvc.perform(get("/"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Haushalt")))
        .andExpect(content().string(containsString("Quest wartet")))
        .andExpect(content().string(containsString("href=\"/haushalt\"")))
        .andExpect(content().string(containsString("href=\"/read-later\"")));
  }
}
