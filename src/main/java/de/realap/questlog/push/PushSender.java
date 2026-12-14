package de.realap.questlog.push;

/**
 * Schickt Nachrichten an alle Geräte mit Abo. Das ist alles, was andere Module vom Push-Versand
 * sehen.
 */
public interface PushSender {

  /** Ob Push eingerichtet ist. Ohne VAPID-Schlüssel läuft die App ohne Benachrichtigungen. */
  boolean enabled();

  /** Schickt die Nachricht an jedes Gerät mit Abo. Ein Gerät, das nicht mehr antwortet, fliegt. */
  void sendToAllDevices(PushMessage message);
}
