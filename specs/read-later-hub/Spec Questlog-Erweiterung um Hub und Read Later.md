# Spec: Questlog-Erweiterung um Hub und Read Later

Repository: github.com/realAP/questlog. Einziger Nutzer ist derzeit AP.

## Ziel

Questlog deckt bisher Haushaltsaufgaben ab (Wäsche, Kochen, Bad, Küche). Die Anwendung wird zu einer Sammlung von Unter-Apps mit getrennten Verantwortlichkeiten erweitert. Dazu gehören eine gemeinsame Einstiegsseite (Hub), der bestehende Haushaltsbereich und als neue Unter-App „Read Later“, eine Leseliste für Artikel und YouTube-Videos.

## Schritt 0: Repository analysieren

Diese Spec entstand aus einem Gespräch, ohne dass der Code von Questlog eingesehen wurde. Vor jeder weiteren Arbeit wird das Repository gründlich gelesen, einschließlich README, CONTEXT.md, docs, entwuerfe, pom.xml, Frontend-Code, Styles und Deployment-Konfiguration (Docker, Coolify). Dabei werden Designsystem, Technologie-Stack, Package-Struktur, Push-Mechanismus und Authentifizierung erfasst.

Die Rollen sind klar verteilt. Diese Spec legt die Idee und die funktionalen Anforderungen fest. Das Repository dient als Vorlage und Orientierung für alle nicht-funktionalen Anforderungen: Design, Technologie-Stack, Code- und Architekturkonventionen, Tests, Deployment und Betrieb. Widerspricht ein technisches Detail dieser Spec den Konventionen des Repositorys, gilt das Repository, und die Abweichung wird AP vor der Umsetzung kurz genannt.

## Verbindliche Vorgaben

Das Designsystem von Questlog wird unverändert übernommen. Layout-Raster, Farben, Formen, Typografie, Komponenten und Abstände stammen aus dem bestehenden Code und werden nicht neu erfunden. Animationen sind für die neuen Bereiche vorerst nicht erforderlich.

Der Technologie-Stack bleibt derselbe wie im bestehenden Projekt. Das Backend läuft in der vorhandenen Spring-Boot-Anwendung.

## Schritt 1: Mocks vor jeder Implementierung

Vor der eigentlichen Umsetzung entstehen statische HTML-Mocks (einfache index.html-Seiten), die das bestehende Designsystem bereits vollständig verwenden. Sie zeigen nur, wie Inhalte angeordnet und strukturiert sind und wie sich die Bedienung anfühlt. Für jede Ansicht werden zwei bis drei Varianten angelegt, aus denen AP auswählt. Erst nach dieser Auswahl beginnt die Implementierung.

Benötigte Mocks:

- Hub-Seite, jeweils in Handy- und Desktop-Breite
- Read-Later-Liste, Handy und Desktop
- Read-Later-Detailansicht beziehungsweise zweispaltige Desktop-Ansicht
- Lesemodus (Zeitbudget und Thema wählen, Vorschläge anzeigen)

## Etappen und Abnahme

Die Umsetzung erfolgt in Etappen. Jede Etappe endet mit einer Abnahme durch AP, und die nächste beginnt erst nach ausdrücklicher Freigabe.

1. Mocks (Schritt 1)
2. Umbau auf Hub und Modulstruktur, Haushaltsbereich als erstes Modul
3. Read Later als MVP

## Architektur

Die Anwendung wird als modularer Monolith mit Spring Modulith aufgebaut, in einem einzigen Maven-Modul. Jede Unter-App erhält ein eigenes Top-Level-Package, zum Beispiel household und readlater, mit eigener Domäne, eigenen Tabellen und eigenen Controllern. Gemeinsam genutzt werden nur Querschnittsthemen wie Security, Push-Versand und Layout. Ein Modulith-Architekturtest stellt sicher, dass kein Modul auf die Interna eines anderen zugreift. Module kommunizieren über Events.

Eine spätere Aufteilung in Maven-Multimodule bleibt möglich, ist aber nicht Teil dieses Auftrags.

## Hub (Einstiegsseite)

Die Einstiegsseite zeigt pro Unter-App eine Kachel. Auf dem Handy stehen die Kacheln untereinander, auf dem Desktop nebeneinander im Raster. Jede Kachel zeigt einen kurzen Live-Status, etwa die Zahl wartender Quests oder ungelesener Einträge. Weitere Unter-Apps sollen sich ohne Umbau ergänzen lassen.

## Read Later

### Datenmodell

Ein Eintrag besteht aus folgenden Feldern:

- URL (normalisiert, für die Duplikaterkennung)
- Titel (wird nachgeladen, falls beim Erfassen nicht vorhanden)
- Typ: Artikel oder Video
- Erfassungsdatum
- Dringlichkeit (optional)
- Erinnerungszeitpunkt (optional)
- Status gelesen/ungelesen sowie Zeitpunkt des Lesens
- Lesezeit (wird beim Markieren als gelesen erfasst und dient als Grundlage für die spätere Lese-Quest)
- archiviert (ja/nein)
- Vorgesehene, vorerst leere Felder für die LLM-Anreicherung: geschätzte Lesedauer, Komplexität, Zusammenfassung, Teaser, Inhalts-Snapshot

Tags sind noch nicht entschieden und werden vorerst nicht umgesetzt.

### Funktionen

- Liste standardmäßig nach Datum sortiert, optional nach Dringlichkeit
- Einträge als gelesen markieren (Pflicht)
- Duplikaterkennung über die normalisierte URL
- Automatische Archivierung lange ungelesener Einträge; archivierte Einträge bleiben auffindbar
- Erinnerungen über den vorhandenen Push-Mechanismus von Questlog. Ob als täglicher Sammel-Digest oder pro Eintrag, ist offen; die Umsetzung soll beide Varianten zulassen.
- Lesemodus: AP gibt ein Zeitbudget (zum Beispiel eine Stunde) und optional ein Thema an. Die App schlägt eine kleine Auswahl von drei bis fünf passenden Einträgen vor statt der ganzen Liste. Hintergrund ist das Gefühl, von der Menge der gespeicherten Artikel überfordert zu sein.

Bei Links, die auf Hacker News diskutiert wurden, wird der Link zum Kommentar-Thread mitgespeichert. Die Zuordnung erfolgt ohne KI über die Algolia-Suche von Hacker News anhand der URL.

### Layout

Auf dem Handy gibt es eine Liste, ein Tipp öffnet die Detailansicht. Auf dem Desktop ist die Ansicht zweispaltig, mit der Liste links und Details sowie Zusammenfassung rechts. Read Later muss auf dem iPhone 15 und in Firefox unter Debian Linux gleichermaßen gut nutzbar sein.

### Erfassung mit minimalem Aufwand

Das Hinzufügen eines Links muss mit so wenigen Handgriffen wie möglich gehen, typischerweise beim Durchscrollen von Hacker News unterwegs. Ein Eintrag wird sofort mit Standardwerten gespeichert; Dringlichkeit und weitere Angaben sind nachträglich und optional.

- Backend: Endpunkt POST /api/readlater, authentifiziert über ein persönliches API-Token. Der Titel wird asynchron nachgeladen.
- iPhone: Apple-Kurzbefehl im Teilen-Menü, der die URL an den Endpunkt sendet. Die Web Share Target API wird von Safari unter iOS nicht unterstützt und scheidet deshalb aus.
- Firefox: Bookmarklet für die Lesezeichenleiste. Eine kleine Firefox-Erweiterung mit Button und Tastenkürzel ist optional für später.
- Innerhalb der App bleibt ein einfaches Formular zum Einfügen eines Links.

## Ausblick, nicht Teil dieses Auftrags

Die folgenden Punkte sollen durch die Architektur vorbereitet, aber noch nicht umgesetzt werden.

- LLM-Anreicherung: Beim Speichern veröffentlicht das Modul ein Event wie ItemSaved. Ein separates Anreicherungsmodul lädt den Inhalt asynchron, schätzt Lesedauer und Komplexität, fasst die Kernaspekte zusammen und schreibt einen motivierenden Teaser, der zum Lesen anregt. Bei YouTube-Videos wird dafür das Transkript verwendet.
- Inhalts-Snapshot gegen tote Links
- Lese-Quest: ein Wochenziel nach dem Questlog-Prinzip, gemessen an der Anzahl gelesener Artikel oder an der Lesezeit. Das Konzept muss noch gestaltet werden.
- Kurze Notiz nach dem Lesen

### LLM-Anbindung über einen separaten Dienst

Das LLM ist nicht Teil von Questlog. Alle LLM-Aufgaben laufen über einen eigenen, selbst gehosteten Spring-Boot-Dienst auf APs Server, der eine tokengesicherte API bereitstellt und dahinter ein Claude-Modell anspricht. Questlog kennt nur diese API und kapselt den Zugriff hinter einer Schnittstelle (Port und Adapter), sodass das Modell dahinter austauschbar bleibt. Aufrufe erfolgen asynchron, und ein Ausfall des Dienstes darf das Speichern von Einträgen nicht blockieren. Dieser Dienst ist ein eigenes, späteres Vorhaben.

Auf diesem Weg wird auch eine Zusammenfassung der Hacker-News-Kommentare möglich.

## Offene Punkte

- Erinnerungen als täglicher Digest oder pro Eintrag (soll im Alltag erprobt werden)
- Tags ja oder nein
- Messgröße für die Lese-Quest
