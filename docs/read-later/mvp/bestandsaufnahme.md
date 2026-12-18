# Bestandsaufnahme für „Plattform: Hub und Modulgrenzen“ und „Read Later: MVP“

Schritt 0 der [Spec](Spec%20Questlog-Erweiterung%20um%20Hub%20und%20Read%20Later.md): Was im Repository steht und was daraus für Hub und Read Later folgt. Stand 2026-11-28, `main` auf `6f53f94`.

## Was da ist

| Bereich | Stand |
|---|---|
| Stack | Spring Boot 4.1, Java 25, Thymeleaf, htmx und Alpine.js als WebJars, Tailwind 4 und daisyUI 5 über die Standalone-CLI, kein Node. PostgreSQL 18, Flyway. |
| Datenzugriff | Spring Data JPA ist laut README der Stack. `reminder` nutzt bisher trotzdem `JdbcClient` mit SQL, ohne dokumentierten Grund. |
| Pakete | Nach Fachlichkeit: `login`, `quest`, `reminder`, `glossary`, `mockup`, `version`. ArchUnit prüft keine Zyklen, keine Schicht-Pakete, keine Field Injection. Spring Modulith gibt es noch nicht. |
| Anmeldung | Ein Benutzer aus Umgebungsvariablen, Formular-Login, signiertes Remember-me-Cookie (acht Wochen). Eine einzige Security-Filterkette, alles außer statischen Dateien braucht Login. |
| Push | `reminder`: Abo pro Gerät (`push_subscription`), Erinnerungen mit Name, Fälligkeit, Titel, Text und Ziel-URL (`reminder`). Ein Job schaut alle 10 s nach fälligen und schickt sie an alle Geräte. Die Seite plant und löscht Erinnerungen selbst über `PUT/DELETE /erinnerungen/{name}`. Nichts darin ist wäschespezifisch. |
| Haushalt | `quest` hat nur die Übersicht unter `/`. Der Ablauf der Wäsche ist ein Entwurf (`mockup`, `draft.js`) mit Zustand im Browser. |
| Design | `DESIGN.md` (seit PR #47 auf `main`). Feste Bausteine: `app.css` (Themes), `icons.html`, `motion-kit.js`. |
| Deployment | Dockerfile (Build im Container), `docker-compose.yml` mit App und PostgreSQL für Coolify, Pipeline mit Tests, statischen Prüfungen, Smoke-Test und Deploy per Coolify-Webhook. |

## Abweichungen zwischen Spec und Repository

Laut Spec gilt bei technischen Widersprüchen das Repository. Diese Punkte musst du vor der Umsetzung kennen:

1. **Kein Desktop-Layout.** `DESIGN.md` sagt: nur das iPhone-Layout, `max-w-md`, ein Desktop-Layout gibt es nicht. Die Spec verlangt den Hub als Raster und Read Later zweispaltig auf dem Desktop. Das ist neu und erweitert das Designsystem. Die Mocks in Etappe 1 legen es fest, danach wird `DESIGN.md` ergänzt.
2. **„Eine Sache im Fokus, keine Liste mit zehn Dingen“** aus `DESIGN.md` gilt für die Quests im Haushalt, nicht für Read Later. Eine Liste ist dort in Ordnung.
3. **Eingabefeld und Listenzeile sind noch nicht gestaltet** (#17, Haushalt: Quest-Logik). Read Later braucht beides, die Mocks nehmen es vorweg.
4. **Spring Modulith ist neu.** Bisher gibt es nur ArchUnit. Die bestehenden Regeln bleiben, Modulith kommt dazu (#54).
5. **Datenzugriff mit JPA.** Read Later nutzt Spring Data JPA mit Entities und Repositories. `reminder` wird beim Umbau zum gemeinsamen Push-Modul (#56) ebenfalls auf JPA umgestellt.
6. **Push ist schon allgemein.** `reminder` wird als Ganzes das gemeinsame Push-Modul (#56). Für Read Later fehlt, dass der Server Erinnerungen selbst plant, nicht nur die Seite.
7. **API-Token braucht eine zweite Filterkette.** Für `/api/readlater` gilt ein Bearer-Token statt Login-Cookie, ohne CSRF (#59). Dazu kommt eine neue Umgebungsvariable in README und `docker-compose.yml`.
8. **Ausgehende Aufrufe sind neu.** Titel nachladen (#60) und die Hacker-News-Suche (#61) rufen fremde Server auf. Auf dem Server muss das erlaubt sein, in der Pipeline laufen die Tests gegen Stubs.

## Reihenfolge

1. Etappe 1 (#51): Mocks unter `docs/read-later/mvp/entwuerfe/`, sobald die Handouts zu Design und Ablauf da sind.
2. Etappe 2 (#52) und Etappe 3 (#53) jeweils nach deiner Freigabe.
