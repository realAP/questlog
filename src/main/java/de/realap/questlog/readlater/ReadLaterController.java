package de.realap.questlog.readlater;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Die Seiten von Read Later: Liste, Archiv, Detail, Mehr und Tags. Auf dem Handy ist das Detail
 * eine eigene Seite, auf dem Desktop steht es rechts neben der Liste.
 */
@Controller
class ReadLaterController {

  static final String VIEW = "readlater/index";
  private static final String PANEL = "panel";

  private final ReadingList list;
  private final TagCatalog catalog;
  private final Listening listening;
  private final Clock clock;

  ReadLaterController(ReadingList list, TagCatalog catalog, Listening listening, Clock clock) {
    this.list = list;
    this.catalog = catalog;
    this.listening = listening;
    this.clock = clock;
  }

  /**
   * Ein Tag im Filter-Sheet.
   *
   * @param name Name
   * @param count Einträge in der aktuellen Ansicht
   * @param active ob gerade danach gefiltert wird
   * @param href setzt den Filter, oder hebt ihn auf, wenn er aktiv ist
   */
  record TagLink(String name, int count, boolean active, String href) {}

  @GetMapping(ReadLaterRoutes.LIST)
  String open(
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      Model model) {
    return page(Place.from(query, tag, null), model);
  }

  /** Die beiden Nebenablagen: lange Liegengebliebenes und Abgehaktes. */
  @GetMapping(ReadLaterRoutes.LIST + "/{shelf:archiv|gelesen}")
  String shelf(
      @PathVariable String shelf,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      Model model) {
    return page(Place.from(query, tag, shelf), model);
  }

  @GetMapping(ReadLaterRoutes.LIST + "/{itemId:\\d+}")
  String detail(
      @PathVariable long itemId,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      @RequestParam(name = "in", required = false) String shelf,
      Model model) {
    ReadLaterItem entry = list.get(itemId);
    var item = ItemView.from(entry, clock, ReadLaterRoutes.item(itemId));
    model.addAttribute("selected", item);
    model.addAttribute("voice", listening.voice(entry));
    model.addAttribute(PANEL, "detail");
    return page(Place.from(query, tag, shelf), model);
  }

  /** Der herausgezogene Artikeltext zum Lesen, so wie er vorgelesen wird. */
  @GetMapping(ReadLaterRoutes.LIST + "/{itemId:\\d+}/text")
  String text(@PathVariable long itemId, Model model) {
    ReadLaterItem entry = list.get(itemId);
    if (entry.getArticleText() == null || entry.getArticleText().isBlank()) {
      throw new NotFound("Text zu " + itemId);
    }
    model.addAttribute("selected", ItemView.from(entry, clock, ReadLaterRoutes.item(itemId)));
    model.addAttribute("article", ArticleView.from(entry));
    model.addAttribute(PANEL, "text");
    return page(Place.from(null, null, null), model);
  }

  /** Alles, was selten gebraucht wird: Archiv, Tags, Verbrauch, Mappe, Teilen. */
  @GetMapping(ReadLaterRoutes.MORE)
  String more(Model model) {
    model.addAttribute(PANEL, "more");
    return page(Place.from(null, null, null), model);
  }

  @GetMapping(ReadLaterRoutes.TAGS)
  String tagPage(@RequestParam(required = false) String tag, Model model) {
    model.addAttribute(PANEL, "tags");
    model.addAttribute("usage", catalog.usage());
    return page(Place.from(null, tag, null), model);
  }

  private String page(Place place, Model model) {
    var view = list.show(new ReadingList.Request(place.query(), place.tag(), place.shelf()));
    Place active = place.withTag(view.activeTag());
    model.addAttribute("place", active);
    List<ItemView> rows =
        view.items().stream()
            .map(item -> ItemView.from(item, clock, active.itemUrl(item.getId())))
            .toList();
    model.addAttribute("rows", rows);
    // Solange ein Titel noch geholt wird, fragt die Liste von selbst nach. Sonst stünde
    // „Titel wird geladen …“ da, bis jemand die Seite neu lädt.
    model.addAttribute("loadingTitles", rows.stream().anyMatch(ItemView::loading));
    model.addAttribute("tagLinks", view.tags().stream().map(t -> link(active, t)).toList());
    model.addAttribute("openList", active.open());
    model.addAttribute("shelfTitle", active.title());
    model.addAttribute("shelfPath", active.path());
    model.addAttribute("inShelf", active.shelfParam());
    model.addAttribute("listUrl", active.listUrl());
    model.addAttribute("clearTagUrl", active.withTag(null).listUrl());
    model.addAttribute("tagsUrl", active.tagsUrl());
    model.addAttribute("archiveCount", view.archiveCount());
    model.addAttribute("readCount", view.readCount());
    model.addAttribute("countText", ListTexts.count(active, view));
    model.addAttribute("emptyText", ListTexts.empty(active));
    model.addAttribute("tagNames", catalog.names());
    model.addAttribute("searching", active.query() != null);
    if (!model.containsAttribute(PANEL)) {
      model.addAttribute(PANEL, "empty");
    }
    return VIEW;
  }

  private static TagLink link(Place place, ReadingList.TagCount count) {
    boolean chosen = count.name().equals(place.tag());
    String href = place.withTag(chosen ? null : count.name()).listUrl();
    return new TagLink(count.name(), count.count(), chosen, href);
  }
}
