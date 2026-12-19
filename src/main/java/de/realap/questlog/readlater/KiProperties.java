package de.realap.questlog.readlater;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Einstellungen für den KI-Container (Prototyp, #86), der den Artikeltext herauszieht.
 *
 * @param url Adresse des Containers, z. B. {@code http://ki:8090}; leer heißt: aus
 * @param timeout so lange darf ein Auftrag dauern; Claude lädt und liest die Seite selbst
 * @param delay so lange nach dem Speichern wird gewartet, bis Titel und Hacker News fertig sind
 * @param attempts so oft wird ein Eintrag versucht, bevor er als fehlgeschlagen gilt
 */
@ConfigurationProperties("questlog.ki")
record KiProperties(
    @DefaultValue("") String url,
    @DefaultValue("5m") Duration timeout,
    @DefaultValue("1m") Duration delay,
    @DefaultValue("3") int attempts) {

  boolean enabled() {
    return url != null && !url.isBlank();
  }
}
