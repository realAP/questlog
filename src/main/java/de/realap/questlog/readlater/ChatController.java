package de.realap.questlog.readlater;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Reden statt nur lesen: das Gespräch zu einem Artikel und die Übersicht über alle Gespräche. Auf
 * dem Handy eigene Seiten, auf dem Desktop rechts neben der Liste.
 */
@Controller
class ChatController {

  private static final String REDIRECT = "redirect:";

  private final Chats chats;
  private final ReadingList list;
  private final ListModel pages;
  private final ReadLaterItemRepository items;
  private final ChatPartner partner;
  private final Clock clock;

  ChatController(
      Chats chats,
      ReadingList list,
      ListModel pages,
      ReadLaterItemRepository items,
      ChatPartner partner,
      Clock clock) {
    this.chats = chats;
    this.list = list;
    this.pages = pages;
    this.items = items;
    this.partner = partner;
    this.clock = clock;
  }

  /** Alle Gespräche an einem Ort – auf dem Handy der einzige Weg zurück in ein altes. */
  @GetMapping(ReadLaterRoutes.TALKS)
  String talks(Model model) {
    List<ChatMessage> recent = chats.recent();
    Map<Long, String> titles =
        // Gelöschte Artikel fallen durch @SQLRestriction schon hier heraus.
        items.findAllById(recent.stream().map(ChatMessage::getItemId).distinct().toList()).stream()
            .collect(Collectors.toMap(ReadLaterItem::getId, ChatController::name, (a, b) -> a));
    model.addAttribute("talks", TalkView.lines(recent, titles, clock));
    model.addAttribute("metaCount", chats.count(null));
    model.addAttribute(ListModel.PANEL, "talks");
    return pages.fill(Place.from(null, null, null), model);
  }

  @GetMapping(ReadLaterRoutes.LIST + "/{itemId:\\d+}/reden")
  String talk(@PathVariable long itemId, Model model) {
    fillTalk(itemId, model);
    model.addAttribute(ListModel.PANEL, "chat");
    return pages.fill(Place.from(null, null, null), model);
  }

  /**
   * Nur der Verlauf, zum Nachfragen, während die Antwort unterwegs ist. Getauscht wird allein die
   * Liste der Beiträge – das Eingabefeld bleibt stehen, sonst verliert man beim Tippen, was man
   * geschrieben hat.
   */
  @GetMapping(ReadLaterRoutes.LIST + "/{itemId:\\d+}/reden/verlauf")
  String history(@PathVariable long itemId, Model model) {
    fillTalk(itemId, model);
    return "readlater/fragments :: talk";
  }

  @PostMapping(ReadLaterRoutes.LIST + "/{itemId:\\d+}/reden")
  String ask(@PathVariable long itemId, @RequestParam String frage, Model model) {
    list.get(itemId);
    if (!frage.isBlank()) {
      chats.answerLater(itemId, chats.ask(itemId, frage));
    }
    return REDIRECT + ReadLaterRoutes.talk(itemId);
  }

  @PostMapping(ReadLaterRoutes.LIST + "/{itemId:\\d+}/reden/loeschen")
  String clear(@PathVariable long itemId) {
    chats.clear(itemId);
    return REDIRECT + ReadLaterRoutes.item(itemId);
  }

  static void bubbles(Model model, List<ChatMessage> messages, boolean meta, ChatPartner partner) {
    boolean waiting = TalkView.waiting(messages);
    model.addAttribute("talk", TalkView.bubbles(messages));
    model.addAttribute("talkWaiting", waiting);
    // Nur nachfragen, solange wirklich jemand wartet – sonst eine Anfrage je Seitenaufruf umsonst.
    model.addAttribute("talkSearching", waiting ? partner.searching() : null);
    model.addAttribute("meta", meta);
  }

  private void fillTalk(long itemId, Model model) {
    bubbles(model, chats.history(itemId), false, partner);
    ReadLaterItem entry = list.get(itemId);
    model.addAttribute("selected", ItemView.from(entry, clock, ReadLaterRoutes.item(itemId)));
    model.addAttribute(
        "talkTitle", entry.getTitle() == null ? entry.getOpenUrl() : entry.getTitle());
    model.addAttribute("talkSummary", entry.getSummary());
  }

  private static String name(ReadLaterItem item) {
    return item.getTitle() == null || item.getTitle().isBlank()
        ? item.getOpenUrl()
        : item.getTitle();
  }
}
