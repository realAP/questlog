package de.realap.questlog.hub;

import de.realap.questlog.household.HouseholdRoutes;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Einstieg in Questlog. Bis die Hub-Seite steht (#57), führt {@code /} direkt in den Haushalt,
 * damit die vom Homescreen gestartete PWA dort landet, wo sie bisher landete.
 */
@Controller
class HubController {

  @GetMapping("/")
  String hub() {
    return "redirect:" + HouseholdRoutes.OVERVIEW;
  }
}
