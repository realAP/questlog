package de.realap.questlog.readlater;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Einstellungen für Read Later.
 *
 * @param apiToken Token für {@code POST /api/readlater}; leer heißt, die API nimmt nichts an
 * @param lookups ob nach dem Speichern Titel und Hacker-News-Thread nachgeladen werden
 * @param allowPrivateHosts ob Seiten im eigenen Netz abgerufen werden dürfen; nur für Tests
 * @param archiveAfter nach dieser Zeit wandert Ungelesenes ins Archiv
 * @param hackerNewsApi Adresse der Algolia-Suche für Hacker News
 * @param fetchTimeout Zeitlimit für jeden Abruf von außen
 */
@ConfigurationProperties("questlog.readlater")
record ReadLaterProperties(
    @DefaultValue("") String apiToken,
    @DefaultValue("true") boolean lookups,
    @DefaultValue("false") boolean allowPrivateHosts,
    @DefaultValue("45d") Duration archiveAfter,
    @DefaultValue("https://hn.algolia.com/api/v1") URI hackerNewsApi,
    @DefaultValue("8s") Duration fetchTimeout) {

  boolean apiEnabled() {
    return apiToken != null && !apiToken.isBlank();
  }
}
