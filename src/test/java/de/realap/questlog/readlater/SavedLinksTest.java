package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import de.realap.questlog.PostgresContainerConfig;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.EnableScenarios;
import org.springframework.modulith.test.Scenario;

/** Gegen eine echte PostgreSQL, weil der eindeutige Index dort die eigentliche Arbeit macht. */
@SpringBootTest
@EnableScenarios
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class SavedLinksTest {

  @Autowired private SavedLinks links;
  @Autowired private ReadLaterItemRepository repository;
  @Autowired private ReadingList list;
  @Autowired private ReadLaterTestData data;

  @BeforeEach
  void emptyTheList() {
    data.clear();
  }

  @Test
  void theSameLinkInAnotherSpellingStaysOneEntry() {
    var first = links.save("https://www.Blog.dev/text/?utm_source=hn", null, List.of());
    var again = links.save("blog.dev/text#absatz", null, List.of());

    assertThat(repository.count()).isEqualTo(1);
    assertThat(first.created()).isTrue();
    assertThat(again.created()).isFalse();
    assertThat(again.item().getId()).isEqualTo(first.item().getId());
    assertThat(again.item().getNormalizedUrl()).isEqualTo("https://blog.dev/text");
  }

  @Test
  void keepsTheAddressAsItCameIn() {
    var item = links.save("https://www.blog.dev/text?utm_source=hn", null, List.of()).item();

    assertThat(item.getUrl()).isEqualTo("https://www.blog.dev/text?utm_source=hn");
    assertThat(item.getSavedAt()).isNotNull();
    assertThat(item.getTitle()).isNull();
  }

  @Test
  void givenTitleIsKeptTidy() {
    var item = links.save("https://blog.dev/text", "  Ein   Titel \n", List.of()).item();

    assertThat(item.getTitle()).isEqualTo("Ein Titel");
  }

  @Test
  void everyYoutubeFormIsTheSameVideoAndCountsAsOne() {
    links.save("https://youtu.be/modulith20", null, List.of());
    links.save("https://www.youtube.com/watch?v=modulith20&t=42", null, List.of());
    links.save("https://m.youtube.com/shorts/modulith20", null, List.of());

    assertThat(repository.count()).isEqualTo(1);
    assertThat(repository.findAll().getFirst().getKind()).isEqualTo(ItemKind.VIDEO);
  }

  @Test
  void tagsGivenWhileSavingFindTheExistingSpelling() {
    links.save("https://blog.dev/eins", null, List.of("Postgres"));
    links.save("https://blog.dev/zwei", null, List.of("postgres", " Architektur "));

    var view = list.show(new ReadingList.Request(null, "POSTGRES", Shelf.OPEN));
    assertThat(view.items()).hasSize(2);
    assertThat(view.activeTag()).isEqualTo("Postgres");
    assertThat(view.tags())
        .extracting(ReadingList.TagCount::name)
        .containsExactly("Postgres", "Architektur");
  }

  @Test
  void savingAnnouncesTheNewEntry(Scenario scenario) {
    scenario
        .stimulate(() -> links.save("https://blog.dev/neu", null, List.of()))
        .andWaitForEventOfType(ItemSaved.class)
        .toArriveAndVerify(event -> {
          assertThat(event.url()).isEqualTo("https://blog.dev/neu");
          assertThat(event.withTitle()).isFalse();
        });
  }
}
