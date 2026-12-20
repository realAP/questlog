package de.realap.questlog.readlater;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Was man mit Einträgen tut: speichern, gelesen markieren und zurück, löschen und zurückholen, Tags
 * geben und nehmen. Kommt die Anfrage von htmx, antwortet es knapp; sonst leitet es mit einem Toast
 * zurück zur Liste.
 */
@Controller
class ItemController {

  private static final String HTMX = "HX-Request";
  private static final String TOAST = "toast";
  private static final String ITEM = ReadLaterRoutes.LIST + "/{itemId:\\d+}";
  private static final String REDIRECT = "redirect:";

  private final ArticleTexts texts;
  private final Summaries summaries;
  private final ReadingList list;
  private final SavedLinks links;
  private final ItemTagging tagging;
  private final Trash trash;
  private final Clock clock;

  ItemController(
      ArticleTexts texts,
      ReadingList list,
      SavedLinks links,
      ItemTagging tagging,
      Trash trash,
      Clock clock,
      Summaries summaries) {
    this.texts = texts;
    this.list = list;
    this.links = links;
    this.tagging = tagging;
    this.trash = trash;
    this.clock = clock;
    this.summaries = summaries;
  }

  @PostMapping(ReadLaterRoutes.LIST)
  String save(
      @RequestParam String url,
      @RequestParam(name = "tags", required = false) List<String> tagNames,
      RedirectAttributes redirect) {
    try {
      var saved = links.save(url, null, tagNames == null ? List.of() : tagNames);
      long itemId = saved.item().getId();
      redirect.addFlashAttribute(
          TOAST,
          saved.created()
              ? Toast.plain("Gespeichert")
              : Toast.show(
                  "Schon gespeichert, " + TimeAgo.since(saved.item().getSavedAt(), clock),
                  "Ansehen",
                  ReadLaterRoutes.item(itemId)));
    } catch (IllegalArgumentException e) {
      redirect.addFlashAttribute(TOAST, Toast.plain("Das ist kein Link"));
    }
    return REDIRECT + ReadLaterRoutes.LIST;
  }

  @PostMapping(ITEM + "/gelesen")
  Object markRead(
      @PathVariable long itemId,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      @RequestParam(name = "in", required = false) String shelf,
      @RequestHeader(name = HTMX, required = false) String htmx,
      RedirectAttributes redirect) {
    list.markRead(itemId);
    if (htmx != null) {
      return ResponseEntity.noContent().build();
    }
    redirect.addFlashAttribute(
        TOAST, Toast.undo("Gelesen", ReadLaterRoutes.item(itemId) + "/ungelesen", Map.of()));
    return REDIRECT + Place.from(query, tag, shelf).listUrl();
  }

  @PostMapping(ITEM + "/ungelesen")
  Object markUnread(
      @PathVariable long itemId, @RequestHeader(name = HTMX, required = false) String htmx) {
    list.markUnread(itemId);
    if (htmx != null) {
      return ResponseEntity.noContent().build();
    }
    return REDIRECT + ReadLaterRoutes.LIST;
  }

  @PostMapping(ITEM + "/loeschen")
  String delete(
      @PathVariable long itemId,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      @RequestParam(name = "in", required = false) String shelf,
      RedirectAttributes redirect) {
    trash.delete(itemId);
    Place place = Place.from(query, tag, shelf);
    redirect.addFlashAttribute(
        TOAST,
        Toast.undo(
            "Gelöscht",
            ReadLaterRoutes.item(itemId) + "/wiederherstellen",
            Map.of("back", place.itemUrl(itemId))));
    return REDIRECT + place.listUrl();
  }

  @PostMapping(ITEM + "/wiederherstellen")
  String restore(@PathVariable long itemId, @RequestParam(defaultValue = "") String back) {
    trash.restore(itemId);
    return REDIRECT + (back.startsWith(ReadLaterRoutes.LIST + "/") ? back : ReadLaterRoutes.LIST);
  }

  /** Rohtext von Hand einfügen, wenn sich der Artikel nicht holen lässt. */
  @PostMapping(ITEM + "/text")
  String pasteText(
      @PathVariable long itemId, @RequestParam String text, RedirectAttributes redirect) {
    try {
      texts.paste(itemId, text);
      redirect.addFlashAttribute(TOAST, Toast.plain("Text übernommen, die KI putzt ihn gerade"));
    } catch (IllegalArgumentException e) {
      redirect.addFlashAttribute(TOAST, Toast.plain("Da war kein Text dabei"));
    }
    return REDIRECT + ReadLaterRoutes.item(itemId);
  }

  @PostMapping(ITEM + "/text/nochmal")
  String retryText(@PathVariable long itemId, RedirectAttributes redirect) {
    texts.retry(itemId);
    redirect.addFlashAttribute(TOAST, Toast.plain("Wird noch einmal versucht"));
    return REDIRECT + ReadLaterRoutes.item(itemId);
  }

  /** Daumen und Anmerkung zur Kurzfassung. */
  @PostMapping(ITEM + "/zusammenfassung/bewerten")
  String rateSummary(
      @PathVariable long itemId,
      @RequestParam(required = false) String vote,
      @RequestParam(required = false) String comment,
      RedirectAttributes redirect) {
    summaries.rate(itemId, vote, comment);
    redirect.addFlashAttribute(TOAST, Toast.plain("Danke, notiert"));
    return REDIRECT + ReadLaterRoutes.item(itemId);
  }

  @PostMapping(ITEM + "/tags")
  @ResponseBody
  List<String> addTag(@PathVariable long itemId, @RequestParam String name) {
    return tagging.add(itemId, name);
  }

  @PostMapping(ITEM + "/tags/entfernen")
  @ResponseBody
  List<String> removeTag(@PathVariable long itemId, @RequestParam String name) {
    return tagging.remove(itemId, name);
  }
}
