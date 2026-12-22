---
name: design-runde
description: Design-Runden für Questlog – Entwürfe als klickbare HTML-Prototypen, Runde für Runde. Nutzen, wenn der User neue Designs, Varianten oder Ideen für einen Bildschirm will, Feedback zu einem Entwurf gibt („nächste Runde“, „mach mal ohne …“) oder fragt, welcher Entwurf aktuell ist.
---

# Design-Runde

Ein Design entsteht in **Runden**. Jede Runde ist eine neue Datei mit nummerierten Varianten. Der User
probiert sie auf dem Handy aus und gibt Feedback. Daraus wird die nächste Runde, bis eine Fassung steht
und er ausdrücklich „bau ein“ sagt. Bis dahin bleibt die App unverändert.

## Ablage

- Entwürfe liegen beim Meilenstein: `docs/<bereich>/<meilenstein>/entwuerfe/`. Die Ordnernamen kommen
  aus dem Meilenstein, klein und ohne Umlaute („Read Later: MVP“ → `docs/read-later/mvp/`).
- Eine Runde ist eine Datei `<thema>-<n>.html`, z. B. `zeile-5.html`. Jede Runde bekommt eine neue
  Datei. Ältere Runden bleiben liegen, zum Vergleich.
- Jede Datei ist eigenständig, braucht keinen Server und funktioniert auf dem Handy. Farben und Maße
  kommen aus `src/main/frontend/app.css` und [`DESIGN.md`](../../../DESIGN.md).
- Dem User nur den Dateipfad nennen. Keine Vorschau-Dienste, keine externen Links.

## Eine Runde bauen

1. **Ausgangspunkt:** Die neueste Runde kopieren. Oben im Kommentar und im Einleitungstext steht die
   Runde, das Datum und was aus dem Feedback folgt, in einem Satz pro Punkt. Feedback des Users gilt
   für alle Varianten der Runde, solange er nichts anderes sagt.
2. **Varianten nummerieren:** fortlaufend über alle Runden eines Themas, nie neu bei 1 und nie
   Buchstaben. Runde 5 macht also bei 26 weiter, wenn Runde 4 bei 25 aufhörte. Verweise zwischen
   Varianten nennen die Nummer („Wie 22, ohne Quelle“).
3. **Marken setzen:** `NEU` für die Varianten dieser Runde, `IN DER APP` für das, was gerade
   ausgeliefert ist, `ALT` mit kurzem Grund („Verworfen: Karten kosten auf dem Handy Platz“).
   Die neuesten Varianten stehen oben, die erste ist beim Öffnen gewählt.
4. **Bedienung:** Jede Variante zum Anfassen: Tippen löst die echte Aktion aus (Toast, Detail, Sheet).
   Schalter „Trefferflächen zeigen“, „Dunkel“ und „Desktop“. „Desktop“ zeigt den Bildschirm so, wie
   die App ihn am PC zeigt (bei Read Later: Liste links 440 px, Detail rechts). Gesten wie Wischen
   brauchen dort einen Ersatz, etwa einen Knopf beim Darüberfahren. Zu jeder Variante zwei bis vier Plus- und
   Minuspunkte.
5. **Beispieldaten:** realistisch und mit Grenzfällen, z. B. lange Titel, 3–4 Tags, Einträge ohne
   optionale Teile. Der User soll sehen, wie viel Platz etwas wirklich braucht.
6. **Weiterleiten:** In `entwuerfe/index.html` steht die neueste Runde ganz oben in einem
   hervorgehobenen Kasten, darunter Links auf die älteren Runden. Jede ältere Runde bekommt oben einen
   Hinweis „Ältere Runde n. Neu: Runde m →“ als grünen Knopf (Klasse `newer` samt Stil; ältere Runden
   haben den Stil nicht immer, dann mit hineinkopieren). Alle Varianten älterer Runden tragen `ALT`.
7. **Prüfen:** Mit Playwright auf Handygröße (390 × 844) und als Desktop, hell und dunkel, jede Variante öffnen und
   antippen. Keine Fehler in der Konsole. Die Bilder selbst ansehen: Ausrichtung, Abstände,
   Abschneiden, Umbruch.
8. **Abschließen:** Commit und Push auf den Branch des Meilensteins, nur der Entwurfsordner. Dem User
   den Pfad, die neuen Nummern mit je einem Satz und eine Empfehlung nennen.

Die Runde ist fertig, wenn die Datei gepusht ist, `index.html` sie oben zeigt, alle älteren Runden auf
sie verweisen und jede Variante hell und dunkel ohne Fehler durchgeklickt ist.

## Wenn dem User die Richtung fehlt

Statt weiterer Varianten die offenen Fragen einzeln stellen, jede mit zwei Möglichkeiten und einem
Vorschlag mit Begründung. Was schon entschieden ist, darüber auflisten. Sagt er „nimm deine
Vorschläge“, wird die nächste Runde **eine** Fassung ohne Varianten.

## Einbauen

Erst wenn der User ausdrücklich „bau ein“ sagt (oder gleich deutlich). Dass ihm eine Variante gefällt,
heißt nur, dass die nächste Runde auf ihr aufbaut. Beim Einbauen gehören dazu:

- die App selbst, mit Tests, `./mvnw verify` grün,
- [`DESIGN.md`](../../../DESIGN.md) beschreibt das Ergebnis und verlinkt die Runde, aus der es kommt,
- neue Bilder unter `docs/design/<bereich>/`, hell und dunkel,
- in der Runde die eingebaute Variante auf `IN DER APP` setzen.
