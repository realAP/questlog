package de.realap.questlog.household.quest;

import de.realap.questlog.household.HouseholdRoutes;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Übersicht: zeigt groß die Quest, die als Nächstes dran ist. */
@Controller
class QuestController {

  @GetMapping(HouseholdRoutes.OVERVIEW)
  String overview() {
    return "household/quest/overview";
  }
}
