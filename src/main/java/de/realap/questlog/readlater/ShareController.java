package de.realap.questlog.readlater;

import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Speichern aus dem Browser per Bookmarklet. Das Bookmarklet öffnet ein kleines Fenster dieser
 * Seite; dort ist man ohnehin angemeldet. So braucht es kein Token und kein CORS, und keine fremde
 * Seite bekommt je etwas Geheimes zu sehen. Ohne Adresse erklärt die Seite die Einrichtung.
 */
@Controller
class ShareController {

  private static final String VIEW = "readlater/share";
  private final SavedLinks links;
  private final Clock clock;

  ShareController(SavedLinks links, Clock clock) {
    this.links = links;
    this.clock = clock;
  }

  @GetMapping(ReadLaterRoutes.SHARE)
  String prepare(
      @RequestParam(required = false) String url,
      @RequestParam(required = false) String title,
      Model model) {
    model.addAttribute("url", url);
    model.addAttribute("title", title);
    model.addAttribute("state", url == null || url.isBlank() ? "setup" : "saving");
    return VIEW;
  }

  @PostMapping(ReadLaterRoutes.SHARE)
  String save(@RequestParam String url, @RequestParam(required = false) String title, Model model) {
    try {
      var saved = links.save(url, title, List.of());
      model.addAttribute("state", saved.created() ? "saved" : "known");
      model.addAttribute("itemUrl", ReadLaterRoutes.item(saved.item().getId()));
      model.addAttribute("age", TimeAgo.since(saved.item().getSavedAt(), clock));
    } catch (IllegalArgumentException e) {
      model.addAttribute("state", "invalid");
    }
    model.addAttribute("url", url);
    return VIEW;
  }
}
