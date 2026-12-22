package de.realap.questlog.readlater;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Die beiden Seiten, die über die Sammlung berichten statt sie zu zeigen: was gelaufen ist (Mappe
 * für die KI) und was es gekostet hat.
 */
@Controller
class ReportController {

  /** Standard für Ja-Nein-Parameter in der Adresse. */
  private static final String FALSE = "false";

  private final Spending costs;
  private final Briefing mappe;
  private final Clock clock;

  ReportController(Spending spending, Briefing briefing, Clock clock) {
    this.costs = spending;
    this.mappe = briefing;
    this.clock = clock;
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
}
