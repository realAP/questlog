package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Zwei Adressen auf dieselbe Seite müssen dieselbe einheitliche Form ergeben. */
class LinkAddressTest {

  @ParameterizedTest
  @CsvSource({
    "https://blog.dev/text, https://blog.dev/text",
    "HTTPS://BLOG.DEV/text, https://blog.dev/text",
    "https://www.blog.dev/text, https://blog.dev/text",
    "https://m.blog.dev/text, https://blog.dev/text",
    "http://blog.dev/text, https://blog.dev/text",
    "blog.dev/text, https://blog.dev/text",
    "https://blog.dev/text/, https://blog.dev/text",
    "https://blog.dev/text#absatz, https://blog.dev/text",
    "https://blog.dev/text?utm_source=hn&utm_medium=web, https://blog.dev/text",
    "https://blog.dev/text?fbclid=xyz, https://blog.dev/text",
    "https://blog.dev/suche?q=rust&utm_source=hn, https://blog.dev/suche?q=rust",
    "https://blog.dev/suche?b=2&a=1, https://blog.dev/suche?a=1&b=2",
    "https://blog.dev:443/text, https://blog.dev/text",
    "http://blog.dev:8080/text, https://blog.dev:8080/text",
  })
  void samePageGivesSameForm(String input, String expected) {
    assertThat(LinkAddress.parse(input).normalized()).isEqualTo(expected);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "https://www.youtube.com/watch?v=modulith20",
        "https://youtu.be/modulith20",
        "https://m.youtube.com/watch?v=modulith20&t=42",
        "https://www.youtube.com/shorts/modulith20",
        "https://www.youtube.com/embed/modulith20",
      })
  void everyYoutubeFormGivesTheSameLink(String input) {
    assertThat(LinkAddress.parse(input).normalized())
        .isEqualTo("https://youtube.com/watch?v=modulith20");
  }

  @Test
  void keepsWhatWasPastedIn() {
    var address = LinkAddress.parse("  https://www.blog.dev/text?utm_source=hn  ");

    assertThat(address.original()).isEqualTo("https://www.blog.dev/text?utm_source=hn");
    assertThat(address.normalized()).isEqualTo("https://blog.dev/text");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   ", "kein link", "ftp://blog.dev/datei", "https://"})
  void refusesWhatIsNoWebAddress(String input) {
    assertThatThrownBy(() -> LinkAddress.parse(input)).isInstanceOf(IllegalArgumentException.class);
  }
}
