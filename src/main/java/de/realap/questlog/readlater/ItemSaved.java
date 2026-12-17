package de.realap.questlog.readlater;

/**
 * Ein neuer Link ist gespeichert. Danach laden Listener den Titel und den Hacker-News-Thread nach;
 * später hängt sich hier auch die KI-Anreicherung an.
 *
 * @param itemId der neue Eintrag
 * @param url die Adresse, wie sie hereinkam
 * @param withTitle ob beim Speichern schon ein Titel mitkam
 */
public record ItemSaved(long itemId, String url, boolean withTitle) {}
