package de.realap.questlog.hub;

/**
 * Eine Unter-App, wie sie auf dem Hub erscheint.
 *
 * @param title Name der Unter-App, etwa „Haushalt“
 * @param icon Name des Symbol-Fragments aus {@code fragments/icons.html}
 * @param route wohin das Antippen führt
 * @param count Zahl rechts in der Zeile; bei 0 bleibt sie weg
 * @param status kurzer Text darunter, etwa „Quests warten“
 * @param order Reihenfolge auf dem Hub, kleinere Zahl steht oben
 */
public record HubEntry(
    String title, String icon, String route, int count, String status, int order) {}
