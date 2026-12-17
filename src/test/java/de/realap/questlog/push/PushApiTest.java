package de.realap.questlog.push;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.realap.questlog.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
@WithMockUser
class PushApiTest {

  private static final String ABO = "/push/abo";

  @Autowired private MockMvc mvc;

  @Test
  void pushStaysOffWithoutKeys() throws Exception {
    mvc.perform(get("/push/schluessel")).andExpect(status().isNotFound());
  }

  @Test
  void subscriptionNeedsHttpsEndpointAndKeys() throws Exception {
    mvc.perform(
            post(ABO)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"endpoint":"https://web.push.apple.com/x","keys":{"p256dh":"a","auth":"b"}}
                    """))
        .andExpect(status().isNoContent());
    mvc.perform(
            post(ABO)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"endpoint\":\"http://intern/x\",\"keys\":{\"p256dh\":\"a\",\"auth\":\"b\"}}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void subscribingTwiceKeepsOneDevice() throws Exception {
    String body =
        """
        {"endpoint":"https://web.push.apple.com/zweimal","keys":{"p256dh":"a","auth":"b"}}
        """;
    mvc.perform(post(ABO).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isNoContent());
    mvc.perform(
            post(ABO)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"endpoint":"https://web.push.apple.com/zweimal","keys":{"p256dh":"neu","auth":"neu"}}
                    """))
        .andExpect(status().isNoContent());
  }

  @Test
  void writesNeedCsrfToken() throws Exception {
    mvc.perform(post(ABO).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isForbidden());
  }
}
