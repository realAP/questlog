package de.realap.questlog.readlater;

import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Die Seiten neben der Liste: die Mappe für die KI, der Verbrauch und der Prompt, mit dem
 * zusammengefasst wird.
 */
@Controller
class ReportController {

  /** Standard für Ja-Nein-Parameter in der Adresse. */
  private static final String FALSE = "false";

  private static final String NOTE = "note";

  private final Spending costs;
  private final Briefing mappe;
  private final Prompts prompts;
  private final Clock clock;

  ReportController(Spending spending, Briefing briefing, Prompts prompts, Clock clock) {
    this.costs = spending;
    this.mappe = briefing;
    this.prompts = prompts;
    this.clock = clock;
  }

  /** Der Prompt fürs Zusammenfassen, zum Ansehen und Ändern. */
  @GetMapping(ReadLaterRoutes.PROMPT)
  String prompt(Model model) {
    model.addAttribute("prompt", prompts.show());
    return "readlater/prompt";
  }

  @PostMapping(ReadLaterRoutes.PROMPT)
  String savePrompt(@RequestParam String text, RedirectAttributes redirect) {
    try {
      prompts.save(text);
      redirect.addFlashAttribute(NOTE, "Gemerkt. Die nächste Zusammenfassung nimmt ihn.");
    } catch (IllegalArgumentException e) {
      redirect.addFlashAttribute(NOTE, "Nicht gespeichert: " + e.getMessage());
      redirect.addFlashAttribute("entwurf", text);
    }
    return "redirect:" + ReadLaterRoutes.PROMPT;
  }

  @PostMapping(ReadLaterRoutes.PROMPT + "/standard")
  String resetPrompt(RedirectAttributes redirect) {
    prompts.reset();
    redirect.addFlashAttribute(NOTE, "Wieder der Standard.");
    return "redirect:" + ReadLaterRoutes.PROMPT;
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
