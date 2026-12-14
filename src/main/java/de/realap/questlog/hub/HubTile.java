package de.realap.questlog.hub;

/**
 * Eine Unter-App zeigt sich auf dem Hub. Jedes Modul, das eine Kachel haben will, stellt eine
 * Implementierung als Bean bereit; der Hub sammelt sie ein, ohne die Module zu kennen.
 */
@FunctionalInterface
public interface HubTile {

  /** Der aktuelle Stand. Wird bei jedem Aufruf des Hubs neu erfragt. */
  HubEntry current();
}
