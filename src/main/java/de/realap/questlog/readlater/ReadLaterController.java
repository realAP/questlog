package de.realap.questlog.readlater;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Die Seiten von Read Later: Liste, Archiv, Detail und Tags. Auf dem Handy ist das Detail eine
 * eigene Seite, auf dem Desktop steht es rechts neben der Liste.
 */
@Controller
class ReadLaterController {

  /** Standard für Ja-Nein-Parameter in der Adresse. */
  private static final String FALSE = "false";

  static final String VIEW = "readlater/index";
  private static final String PANEL = "panel";

  private final ReadingList list;
  private final TagCatalog catalog;
  private final Listening listening;
  private final Spending costs;
  private final Briefing mappe;
  private final Clock clock;

  ReadLaterController(
      ReadingList list,
      TagCatalog catalog,
      Listening listening,
      Clock clock,
      Spending spending,
      Briefing briefing) {
    this.list = list;
    this.catalog = catalog;
    this.listening = listening;
    this.clock = clock;
    this.costs = spending;
    this.mappe = briefing;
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

  /** Die Sammlung als JSON, zum Weitergeben an eine KI. */
  @GetMapping(ReadLaterRoutes.BRIEFING)
  String briefing(
      @RequestParam(defaultValue = FALSE) boolean alle, Model model, HttpServletResponse out) {
    Briefing.Folder folder = mappe.folder(!alle, Instant.now(clock));
    model.addAttribute("folder", folder);
    model.addAttribute("json", mappe.asJson(folder));
    model.addAttribute("alle", alle);
    out.setHeader("Cache-Control", "no-store");
    return "readlater/briefing";
  }

  /** Dasselbe zum Herunterladen. */
  @GetMapping(value = ReadLaterRoutes.BRIEFING + ".json", produces = "application/json")
  @ResponseBody
  Briefing.Folder briefingJson(@RequestParam(defaultValue = FALSE) boolean alle) {
    return mappe.folder(!alle, Instant.now(clock));
  }

  /** Was die beiden Dienste bisher gekostet haben. */
  @GetMapping(ReadLaterRoutes.SPENDING)
  String spending(Model model) {
    model.addAttribute("overview", costs.overview());
    return "readlater/spending";
  }

  @GetMapping(ReadLaterRoutes.ARCHIVE)
  String archive(
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      Model model) {
    return page(Place.from(query, tag, Place.IN_ARCHIVE), model);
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
    model.addAttribute(
        "rows",
        view.items().stream()
            .map(item -> ItemView.from(item, clock, active.itemUrl(item.getId())))
            .toList());
    model.addAttribute("tagLinks", view.tags().stream().map(t -> link(active, t)).toList());
    model.addAttribute("listUrl", active.listUrl());
    model.addAttribute("clearTagUrl", active.withTag(null).listUrl());
    model.addAttribute("tagsUrl", active.tagsUrl());
    model.addAttribute("archiveCount", view.archiveCount());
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
