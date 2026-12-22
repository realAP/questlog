package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import de.realap.questlog.PostgresContainerConfig;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Liste, Suche, Tag-Filter und Gelesen, gegen PostgreSQL. */
@SpringBootTest
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class ReadingListTest {

  private static final String POSTGRES = "Postgres";

  @Autowired private SavedLinks links;
  @Autowired private ReadingList list;
  @Autowired private ReadLaterTestData data;

  private long queue;
  private long flags;
  private long vacuum;

  @BeforeEach
  void threeArticles() {
    data.clear();
    queue =
        save(
            "https://blog.dev/queue",
            "Warum wir unsere Queue zurück nach Postgres geholt haben",
            POSTGRES);
    flags = save("https://blog.dev/flags", "The hidden cost of feature flags", "Architektur");
    vacuum = save("https://blog.dev/vacuum", "Understanding Postgres VACUUM", POSTGRES);
  }

  private long save(String url, String title, String tag) {
    return links.save(url, title, List.of(tag)).item().getId();
  }

  private List<Long> ids(ReadingList.View view) {
    return view.items().stream().map(ReadLaterItem::getId).toList();
  }

  @Test
  void showsWhatIsOpenNewestFirst() {
    var view = list.show(new ReadingList.Request(null, null, Shelf.OPEN));

    assertThat(ids(view)).containsExactly(vacuum, flags, queue);
    assertThat(view.openCount()).isEqualTo(3);
  }

  @Test
  void readingTakesAnEntryOffTheListAndUndoBringsItBack() {
    list.markRead(flags);
    assertThat(ids(list.show(new ReadingList.Request(null, null, Shelf.OPEN))))
        .containsExactly(vacuum, queue);

    list.markUnread(flags);
    assertThat(ids(list.show(new ReadingList.Request(null, null, Shelf.OPEN))))
        .containsExactly(vacuum, flags, queue);
  }

  @Test
  void whatIsReadMovesToItsOwnShelfAndNotIntoTheArchive() {
    list.markRead(flags);

    var read = list.show(new ReadingList.Request(null, null, Shelf.READ));
    assertThat(ids(read)).containsExactly(flags);
    assertThat(read.readCount()).isEqualTo(1);
    assertThat(list.show(new ReadingList.Request(null, null, Shelf.ARCHIVE)).items()).isEmpty();
    assertThat(ids(list.show(new ReadingList.Request(null, null, Shelf.OPEN))))
        .containsExactly(vacuum, queue);
  }

  @Test
  void searchNeedsEveryWordInTheTitleAndIgnoresCase() {
    var view = list.show(new ReadingList.Request("postgres QUEUE", null, Shelf.OPEN));

    assertThat(ids(view)).containsExactly(queue);
  }

  @Test
  void searchAlsoFindsWhatWasRead() {
    list.markRead(vacuum);

    var view = list.show(new ReadingList.Request("postgres", null, Shelf.OPEN));

    assertThat(ids(view)).containsExactly(vacuum, queue);
    assertThat(view.items().getFirst().isRead()).isTrue();
  }

  @Test
  void searchTakesPercentSignsLiterally() {
    assertThat(list.show(new ReadingList.Request("%", null, Shelf.OPEN)).items()).isEmpty();
  }

  @Test
  void tagFilterCombinesWithSearchAndCountsInTheView() {
    var view = list.show(new ReadingList.Request(null, "postgres", Shelf.OPEN));

    assertThat(ids(view)).containsExactly(vacuum, queue);
    assertThat(view.baseCount()).isEqualTo(3);
    assertThat(view.tags())
        .containsExactly(
            new ReadingList.TagCount(POSTGRES, 2), new ReadingList.TagCount("Architektur", 1));

    var combined = list.show(new ReadingList.Request("vacuum", POSTGRES, Shelf.OPEN));
    assertThat(ids(combined)).containsExactly(vacuum);
  }
}
