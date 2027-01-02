package de.realap.questlog.readlater;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/**
 * Füllt das Modell der Read-Later-Seite: Liste links, Zähler, Tags, Ablage. Rechts hängt je nach
 * Aufruf ein anderes Feld daran – Detail, Text, Mehr, Tags oder ein Gespräch. Deshalb liegt das
 * hier und nicht in einem der Controller.
 */
@Component
class ListModel {

  static final String VIEW = "readlater/index";
  static final String PANEL = "panel";

  private final ReadingList list;
  private final TagCatalog catalog;
  private final Chats chats;
  private final Clock clock;

  ListModel(ReadingList list, TagCatalog catalog, Chats chats, Clock clock) {
    this.list = list;
    this.catalog = catalog;
    this.chats = chats;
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

  String fill(Place place, Model model) {
    var view = list.show(new ReadingList.Request(place.query(), place.tag(), place.shelf()));
    Place active = place.withTag(view.activeTag());
    model.addAttribute("place", active);
    List<ItemView> rows =
        view.items().stream()
            .map(item -> ItemView.from(item, clock, active.itemUrl(item.getId())))
            .toList();
    model.addAttribute("rows", rows);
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
    model.addAttribute("talkCount", chats.talks());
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
