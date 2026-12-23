package de.realap.questlog.readlater;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Das übergeordnete Gespräch: nicht über einen Artikel, sondern über die ganze Sammlung — was
 * zusammenhängt, was sich wiederholt, was zuerst dran ist. Es hängt an keinem Eintrag und bleibt
 * stehen, auch wenn einzelne Artikel verschwinden.
 */
@Controller
class MetaChatController {

  private static final String REDIRECT = "redirect:";

  private final Chats chats;
  private final ChatContext context;
  private final ListModel pages;
  private final ChatPartner partner;

  MetaChatController(Chats chats, ChatContext context, ListModel pages, ChatPartner partner) {
    this.chats = chats;
    this.context = context;
    this.pages = pages;
    this.partner = partner;
  }

  /** Das übergeordnete Gespräch: nicht über einen Artikel, sondern über die ganze Sammlung. */
  @GetMapping(ReadLaterRoutes.META)
  String meta(Model model) {
    fill(model);
    model.addAttribute(ListModel.PANEL, "chat");
    return pages.fill(Place.from(null, null, null), model);
  }

  @GetMapping(ReadLaterRoutes.META + "/verlauf")
  String metaHistory(Model model) {
    fill(model);
    return "readlater/fragments :: talk";
  }

  @PostMapping(ReadLaterRoutes.META)
  String askMeta(@RequestParam String frage) {
    if (!frage.isBlank()) {
      chats.answerLater(null, chats.ask(null, frage));
    }
    return REDIRECT + ReadLaterRoutes.META;
  }

  @PostMapping(ReadLaterRoutes.META + "/loeschen")
  String clearMeta() {
    chats.clear(null);
    return REDIRECT + ReadLaterRoutes.TALKS;
  }

  private void fill(Model model) {
    ChatController.bubbles(model, chats.history(null), true, partner);
    model.addAttribute("talkTitle", "Über alles reden");
    model.addAttribute("talkSummary", null);
    model.addAttribute("metaLine", context.line());
  }
}
