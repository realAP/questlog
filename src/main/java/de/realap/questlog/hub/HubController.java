package de.realap.questlog.hub;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/** Einstieg in Questlog: eine Zeile je Unter-App. */
@Controller
class HubController {

  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN);

  private final HubTiles tiles;
  private final Clock clock;

  HubController(HubTiles tiles, Clock clock) {
    this.tiles = tiles;
    this.clock = clock;
  }

  @GetMapping("/")
  String show(Model model) {
    model.addAttribute("today", LocalDate.now(clock).format(DATE));
    model.addAttribute("apps", tiles.entries());
    return "hub/index";
  }
}
