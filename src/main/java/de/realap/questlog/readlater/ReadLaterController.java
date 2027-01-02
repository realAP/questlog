package de.realap.questlog.readlater;

import java.time.Clock;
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

  static final String VIEW = ListModel.VIEW;
  private static final String PANEL = ListModel.PANEL;

  private final ReadingList list;
  private final TagCatalog catalog;
  private final Chats chats;
  private final ListModel pages;
  private final Listening listening;
  private final Clock clock;

  ReadLaterController(
      ReadingList list,
      TagCatalog catalog,
      Chats chats,
      ListModel pages,
      Listening listening,
      Clock clock) {
    this.list = list;
    this.catalog = catalog;
    this.chats = chats;
    this.pages = pages;
    this.listening = listening;
    this.clock = clock;
  }

  @GetMapping(ReadLaterRoutes.LIST)
  String open(
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      Model model) {
    return pages.fill(Place.from(query, tag, null), model);
  }

  /** Die beiden Nebenablagen: lange Liegengebliebenes und Abgehaktes. */
  @GetMapping(ReadLaterRoutes.LIST + "/{shelf:archiv|gelesen}")
  String shelf(
      @PathVariable String shelf,
      @RequestParam(name = "q", required = false) String query,
      @RequestParam(required = false) String tag,
      Model model) {
    return pages.fill(Place.from(query, tag, shelf), model);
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
    model.addAttribute("itemTalks", chats.count(itemId));
    model.addAttribute(PANEL, "detail");
    return pages.fill(Place.from(query, tag, shelf), model);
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
    return pages.fill(Place.from(null, null, null), model);
  }

  /** Alles, was selten gebraucht wird: Archiv, Tags, Verbrauch, Mappe, Teilen. */
  @GetMapping(ReadLaterRoutes.MORE)
  String more(Model model) {
    model.addAttribute(PANEL, "more");
    return pages.fill(Place.from(null, null, null), model);
  }

  @GetMapping(ReadLaterRoutes.TAGS)
  String tagPage(@RequestParam(required = false) String tag, Model model) {
    model.addAttribute(PANEL, "tags");
    model.addAttribute("usage", catalog.usage());
    return pages.fill(Place.from(null, tag, null), model);
  }
}
