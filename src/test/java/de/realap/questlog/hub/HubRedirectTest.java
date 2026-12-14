package de.realap.questlog.hub;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import de.realap.questlog.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

/** Der Einstieg vom Homescreen landet im Haushalt, solange die Hub-Seite fehlt (#57). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@WithMockUser
class HubRedirectTest {

  @Autowired private MockMvc mvc;

  @Test
  void rootLeadsToTheHousehold() throws Exception {
    mvc.perform(get("/")).andExpect(redirectedUrl("/haushalt"));
  }
}
