# KI-Dienst für Questlog (Idee, noch zu verfeinern)

Meilenstein: „Phase 4: [KI] KI-Dienst und Anreicherung“ (Etappe 1 #71, Etappe 2 #77). Stand 2026-12-13, nach Angaben von AP.

## Ziel

Eine eigene Phase nur für das Thema KI. Es gibt einen eigenen KI-Dienst, den mehrere Clients nutzen können. Read Later ist der erste Client, weitere Dienste sollen folgen.

## Aufbau

```
Questlog (Client)  ──Secret──▶  Wächter / Proxy (Spring Boot)  ──▶  Firewall  ──▶  Sandbox mit KI
                                 Frontend: Secrets verwalten                     anderer Host, ein Port nach außen
                                 leitet Anfragen weiter
```

- **Sandbox:** Die KI läuft auf einem anderen Host in einer Sandbox. Nach außen ist genau ein Port offen, davor liegt die Firewall.
- **Wächter (Proxy):** ein kleines Spring-Boot-Backend. Er steht im Weg jeder Anfrage, prüft das Secret des Clients und leitet die Anfrage an die Sandbox weiter.
- **Frontend zur Verwaltung:** Der Wächter bekommt vorerst ein kleines eigenes Frontend, in dem AP Secrets und Ähnliches verwaltet (anlegen, ansehen, widerrufen).
- **Weiterleitung in die Sandbox:** noch offen und vorerst nicht relevant. Denkbar sind ein Aufruf über die Kommandozeile, Kommunikation zwischen Prozessen, ein eigener Dienst in der Sandbox oder etwas von außen. AP schaut sich das später genauer an.

## Zwei Arten von Endpunkten

1. **Allgemeiner Endpunkt:** Man schickt etwas hin, und jede Anfrage läuft in einer neuen Session. Es gibt keinen Zustand zwischen zwei Anfragen.
2. **Projektspezifische Endpunkte:** Für ein Projekt (zuerst Read Later) gibt es einen eigenen Endpunkt, der ausprogrammiert wird, z. B. mit hinterlegtem Prompt und festem Ergebnisformat.

## Antwort

Die Antwort kommt später, nicht in derselben Anfrage (asynchron). Dafür muss noch festgelegt werden:
- das **Ausgabeformat**, damit der Client das Ergebnis maschinell weiterverarbeiten kann (z. B. JSON mit festem Schema je projektspezifischem Endpunkt)
- wie die Antwort zum Client kommt (abholen oder Rückruf)

## Wo der Code liegt

Der Client-Teil gehört zu Questlog. Vorerst kommt auch das Feature selbst (Wächter, Dienst-Anbindung) in dieses Repository, weil Questlog es zuerst braucht. Später wird es ein eigenes Projekt. Deshalb muss es von Anfang an sauber getrennt sein, als eigenes Modul ohne Abhängigkeiten zum Rest von Questlog.

## Offene Fragen

Entschieden am 2026-12-13: Der Wächter ist ein Proxy mit eigenem Frontend für die Secrets. Es gibt einen allgemeinen und projektspezifische Endpunkte. Die Antwort kommt asynchron.

1. **Prompt beim allgemeinen Endpunkt** (#75): Schickt der Client den Prompt komplett mit? Bei den projektspezifischen Endpunkten ist er hinterlegt.
2. **Ausgabeformat** (#78): Welche Struktur hat das Ergebnis, und gibt es ein Schema je Endpunkt?
3. **Rückweg** (#78): Holt der Client das Ergebnis ab (Polling über eine Auftrags-ID), oder ruft der Wächter den Client zurück (Webhook)?
4. **Secrets** (#79): Laufen sie ab? Eins pro Client oder pro Projekt? Wie meldet sich AP im Frontend an?
5. **Weiterleitung in die Sandbox** (#74): CLI, Kommunikation zwischen Prozessen oder ein Dienst in der Sandbox. Das ist ein späteres technisches Thema.
6. **Welches LLM** läuft in der Sandbox: ein lokales Modell oder eine externe API?
7. **Host und Sandbox:** Welcher Host, Docker oder VM, Bereitstellung über Coolify?
8. **Trennung:** Gleiches Repository als eigenes Maven-Modul oder eigener Ordner mit eigenem Build?

## Erste Clients

- Read Later: Zusammenfassung, Teaser, Lesedauer, Komplexität (#69), Kategorisierung (#70)
- Später möglich: Analyse-Modus für Trends auf Hacker News (#66)
