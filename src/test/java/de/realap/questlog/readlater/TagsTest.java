package de.realap.questlog.readlater;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import de.realap.questlog.PostgresContainerConfig;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** Umbenennen, Zusammenführen und Löschen von Tags, gegen PostgreSQL. */
@SpringBootTest
@Import({PostgresContainerConfig.class, ReadLaterTestData.class})
class TagsTest {

  private static final String POSTGRES = "Postgres";
  private static final String PGSQL = "PostgreSQL";
  private static final String DATABASES = "Datenbanken";

  @Autowired private SavedLinks links;
  @Autowired private TagCatalog catalog;
  @Autowired private ItemTagging tagging;
  @Autowired private ReadingList list;
  @Autowired private ReadLaterTestData data;

  private long both;
  private long onlyPgsql;

  @BeforeEach
  void tagged() {
    data.clear();
    both = links.save("https://blog.dev/beide", "Beide", List.of(POSTGRES, PGSQL)).item().getId();
    onlyPgsql = links.save("https://blog.dev/pg", "Nur pg", List.of(PGSQL)).item().getId();
  }

  private long idOf(String name) {
    return catalog.usage().stream()
        .filter(usage -> usage.name().equals(name))
        .findFirst()
        .orElseThrow()
        .tagId();
  }

  private List<String> tagsOf(long itemId) {
    return list.get(itemId).getTagNames();
  }

  @Test
  void countsHowOftenEachTagIsUsed() {
    assertThat(catalog.usage())
        .extracting(TagCatalog.Usage::name, TagCatalog.Usage::count)
        .containsExactly(tuple(PGSQL, 2), tuple(POSTGRES, 1));
  }

  @Test
  void addingKeepsTheExistingSpellingAndRemovingLeavesTheTag() {
    assertThat(tagging.add(onlyPgsql, "postgres")).containsExactly(POSTGRES, PGSQL);
    assertThat(tagging.remove(onlyPgsql, "POSTGRES")).containsExactly(PGSQL);
    assertThat(catalog.names()).containsExactly(POSTGRES, PGSQL);
  }

  @Test
  void renameChangesTheNameEverywhere() {
    assertThat(catalog.wouldMerge(idOf(POSTGRES), DATABASES)).isFalse();

    assertThat(catalog.rename(idOf(POSTGRES), DATABASES)).isEqualTo(DATABASES);
    assertThat(tagsOf(both)).containsExactly(DATABASES, PGSQL);
  }

  @Test
  void renamingToAnExistingNameMergesWithoutDuplicates() {
    assertThat(catalog.wouldMerge(idOf(POSTGRES), "postgresql")).isTrue();

    assertThat(catalog.rename(idOf(POSTGRES), "postgresql")).isEqualTo(PGSQL);
    assertThat(tagsOf(both)).containsExactly(PGSQL);
    assertThat(tagsOf(onlyPgsql)).containsExactly(PGSQL);
    assertThat(catalog.usage())
        .extracting(TagCatalog.Usage::name, TagCatalog.Usage::count)
        .containsExactly(tuple(PGSQL, 2));
  }

  @Test
  void deleteRemovesTheTagAndUndoPutsItBack() {
    TagCatalog.Removed removed = catalog.delete(idOf(PGSQL));

    assertThat(removed.name()).isEqualTo(PGSQL);
    assertThat(removed.itemIds()).containsExactlyInAnyOrder(both, onlyPgsql);
    assertThat(tagsOf(both)).containsExactly(POSTGRES);
    assertThat(tagsOf(onlyPgsql)).isEmpty();

    catalog.restore(removed.name(), removed.itemIds());

    assertThat(tagsOf(both)).containsExactly(POSTGRES, PGSQL);
    assertThat(tagsOf(onlyPgsql)).containsExactly(PGSQL);
  }
}
