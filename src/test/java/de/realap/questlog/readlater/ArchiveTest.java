package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;

import de.realap.questlog.PostgresContainerConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/** Der nächtliche Job legt nach 45 Tagen beiseite, was ungelesen blieb; mit fester Uhr. */
@SpringBootTest
@Import({PostgresContainerConfig.class, ReadLaterTestData.class, ArchiveTest.FixedClock.class})
class ArchiveTest {

  static final Instant NOW = Instant.parse("2026-12-17T10:00:00Z");

  @Autowired private ReadLaterItemRepository repository;
  @Autowired private ReadingList list;
  @Autowired private ReadLaterTestData data;

  @BeforeEach
  void empty() {
    data.clear();
  }

  private long savedDaysAgo(String path, int days, String title) {
    var item =
        new ReadLaterItem(
            LinkAddress.parse("https://blog.dev/" + path), NOW.minus(Duration.ofDays(days)));
    item.setTitle(title);
    return repository.save(item).getId();
  }

  @Test
  void archivesWhatStayedUnreadForMoreThan45Days() {
    long oldButRead = savedDaysAgo("gelesen", 60, null);
    list.markRead(oldButRead);
    final long old = savedDaysAgo("alt", 46, null);
    final long recent = savedDaysAgo("neu", 44, null);

    list.archiveStale();

    assertThat(repository.findById(old).orElseThrow().isArchived()).isTrue();
    assertThat(repository.findById(recent).orElseThrow().isArchived()).isFalse();
    assertThat(repository.findById(oldButRead).orElseThrow().isArchived()).isFalse();
    var archive = list.show(new ReadingList.Request(null, null, Shelf.ARCHIVE));
    assertThat(archive.items()).extracting(ReadLaterItem::getId).containsExactly(old);
    assertThat(archive.archiveCount()).isEqualTo(1);
    assertThat(list.show(new ReadingList.Request(null, null, Shelf.OPEN)).items())
        .extracting(ReadLaterItem::getId)
        .containsExactly(recent);
  }

  @Test
  void searchStillFindsTheArchive() {
    savedDaysAgo("raft", 50, "Notes on Raft");
    list.archiveStale();

    var found = list.show(new ReadingList.Request("raft", null, Shelf.OPEN));

    assertThat(found.items()).singleElement().matches(ReadLaterItem::isArchived);
  }

  /** Die Uhr steht, damit „vor 45 Tagen“ immer dasselbe heißt. */
  @TestConfiguration(proxyBeanMethods = false)
  static class FixedClock {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(NOW, ZoneOffset.UTC);
    }
  }
}
