package de.realap.questlog.readlater;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Tags verwalten: umbenennen, zusammenführen, löschen und das Löschen rückgängig machen. Ein
 * aktiver Filter geht beim Umbenennen mit und fällt beim Löschen weg.
 */
@Controller
class TagController {

  private static final String TOAST = "toast";
  private static final String REDIRECT = "redirect:";
  private final TagCatalog catalog;

  TagController(TagCatalog catalog) {
    this.catalog = catalog;
  }

  @PostMapping(ReadLaterRoutes.TAGS + "/{tagId:\\d+}/umbenennen")
  String rename(
      @PathVariable long tagId,
      @RequestParam String name,
      @RequestParam(required = false) String tag,
      @RequestParam(required = false) String old,
      RedirectAttributes redirect) {
    boolean merge = catalog.wouldMerge(tagId, name);
    String result = catalog.rename(tagId, name);
    redirect.addFlashAttribute(
        TOAST,
        Toast.plain(
            merge ? "Mit „" + result + "“ zusammengeführt" : "Umbenannt in „" + result + "“"));
    boolean filterFollows = tag != null && tag.equalsIgnoreCase(old);
    return REDIRECT + Place.from(null, filterFollows ? result : tag, null).tagsUrl();
  }

  @PostMapping(ReadLaterRoutes.TAGS + "/{tagId:\\d+}/loeschen")
  String delete(
      @PathVariable long tagId,
      @RequestParam(required = false) String tag,
      RedirectAttributes redirect) {
    TagCatalog.Removed removed = catalog.delete(tagId);
    String ids = removed.itemIds().stream().map(String::valueOf).collect(Collectors.joining(","));
    boolean filterGone = tag != null && tag.equalsIgnoreCase(removed.name());
    String keep = filterGone ? removed.name() : tag;
    redirect.addFlashAttribute(
        TOAST,
        Toast.undo(
            "„" + removed.name() + "“ gelöscht",
            ReadLaterRoutes.TAGS + "/wiederherstellen",
            Map.of("name", removed.name(), "items", ids, "tag", keep == null ? "" : keep)));
    return REDIRECT + Place.from(null, filterGone ? null : tag, null).tagsUrl();
  }

  @PostMapping(ReadLaterRoutes.TAGS + "/wiederherstellen")
  String restore(
      @RequestParam String name,
      @RequestParam(defaultValue = "") String items,
      @RequestParam(required = false) String tag) {
    List<Long> ids =
        Arrays.stream(items.split(","))
            .map(String::strip)
            .filter(part -> part.matches("\\d+"))
            .map(Long::valueOf)
            .toList();
    catalog.restore(name, ids);
    return REDIRECT + Place.from(null, tag, null).tagsUrl();
  }
}
