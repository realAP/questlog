package de.realap.questlog.readlater;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.realap.questlog.PostgresContainerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** {@code POST /api/readlater} mit persönlichem Token; das Token steht in der Testkonfiguration. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class ReadLaterApiTest {

  private static final String LINK = "{\"url\":\"https://www.blog.dev/api?utm_source=hn\"}";

  @Autowired private MockMvc mvc;
  @Autowired private ReadLaterTestData data;

  @BeforeEach
  void empty() {
    data.clear();
  }

  private static MockHttpServletRequestBuilder save(String body) {
    return post("/api/readlater").contentType(MediaType.APPLICATION_JSON).content(body);
  }

  private static MockHttpServletRequestBuilder save(String body, String authorization) {
    return save(body).header(HttpHeaders.AUTHORIZATION, authorization);
  }

  @Test
  void withoutTokenNothingIsSaved() throws Exception {
    mvc.perform(save(LINK)).andExpect(status().isUnauthorized());
  }

  @Test
  void wrongTokenIsRefused() throws Exception {
    mvc.perform(save(LINK, "Bearer falsch")).andExpect(status().isUnauthorized());
    mvc.perform(save(LINK, "test-token")).andExpect(status().isUnauthorized());
  }

  @Test
  void newLinkIsCreatedAndTheSameLinkAgainIsOnlyPointedOut() throws Exception {
    mvc.perform(save(LINK, "Bearer test-token"))
        .andExpect(status().isCreated())
        .andExpect(header().string(HttpHeaders.LOCATION, startsWith("/read-later/")))
        .andExpect(jsonPath("$.created").value(true))
        .andExpect(jsonPath("$.message").value("Gespeichert"));

    mvc.perform(save("{\"url\":\"blog.dev/api/\"}", "Bearer test-token"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.created").value(false))
        .andExpect(jsonPath("$.message").value("Schon gespeichert, heute"));
  }

  @Test
  void somethingThatIsNoLinkIsRefused() throws Exception {
    mvc.perform(save("{\"url\":\"kein link\"}", "Bearer test-token"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void theApiNeedsNoCsrfButThePagesStillDo() throws Exception {
    mvc.perform(post("/read-later").param("url", "https://blog.dev/x"))
        .andExpect(status().isForbidden());
  }
}
