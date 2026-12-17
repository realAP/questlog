package de.realap.questlog.push;

/**
 * Eine Nachricht, wie sie auf dem Gerät erscheint.
 *
 * @param title fette erste Zeile
 * @param body Text darunter
 * @param url Adresse in Questlog, die das Antippen öffnet
 * @param tag Name der Nachricht; eine neue mit gleichem Namen ersetzt die alte auf dem Gerät
 */
public record PushMessage(String title, String body, String url, String tag) {}
