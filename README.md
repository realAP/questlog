# Questlog

Questlog nimmt bei wiederkehrenden Haushaltsaufgaben die Planung ab: Jede Quest ist eine feste
Kette kleiner Schritte, Wartezeiten laufen auf dem Server, und eine Push-Nachricht meldet, wann es
weitergeht.

Stack: Spring Boot 4.1, Java 25, Thymeleaf, Spring Security, Spring Data JPA, Flyway, PostgreSQL 18,
daisyUI 5 auf Tailwind 4. Ausgeliefert als PWA.

## Meilensteine

Ein Meilenstein ist **ein Feature, das sich nicht in einem einzigen Issue abbilden lässt** – keine
Phase, kein Zeitraum, keine Version. Er heißt `<Bereich>: <Feature>`, zum Beispiel
`Read Later: MVP` oder `Plattform: Hub und Modulgrenzen`. Keine Nummern: Es gibt keine
Reihenfolge, in der die Bereiche abgearbeitet werden.

Der Bereich trennt die Arbeit an der Plattform von der Arbeit an einer einzelnen Unter-App und
steht zusätzlich als Label an jedem Issue, damit er sich über alle Meilensteine hinweg filtern
lässt:

| Bereich | Label | Bedeutung |
| --- | --- | --- |
| Plattform | `bereich:plattform` | Betrifft alle: Gerüst, Deployment, Login, Hub, Modulgrenzen, Push, Design-System |
| Haushalt | `bereich:haushalt` | Unter-App Haushalt |
| Read Later | `bereich:read-later` | Unter-App Read Later |
| KI | `bereich:ki` | Geteilter KI-Dienst |

Was aufeinander aufbaut, steht nicht im Meilenstein, sondern als Voraussetzung in dem Issue, das
man zuerst anfassen würde (`Voraussetzung: #71`). Dort liest man es beim Arbeiten auch.

Ein Issue ohne Meilenstein ist Vorrat: eine Idee oder Kleinigkeit, die noch zu keinem Feature
gehört. Das Bereichs-Label hat es trotzdem.

## Entwicklung

```bash
./mvnw verify            # Build, alle Tests (Testcontainers, Docker nötig) und statische Prüfungen
./mvnw spotless:apply    # Code formatieren
scripts/smoke-test.sh    # Image bauen, docker-compose.yml starten, Endpunkte prüfen
```

### Lokal starten

```bash
docker compose --env-file .env.local -f docker-compose.yml -f compose.local.yml up --build
```

Dann `http://localhost:3000` öffnen, Anmeldung **test** / **test**. Beenden mit `Strg+C`,
Datenbank wegwerfen mit `… down -v` statt `up --build`.

`compose.local.yml` veröffentlicht die Ports (App 3000, PostgreSQL 3432), `.env.local` enthält
Wegwerf-Zugangsdaten. Beides gilt nur lokal: In Coolify läuft ausschließlich `docker-compose.yml`,
dort macht Traefik die App erreichbar und die Zugangsdaten kommen aus den Umgebungsvariablen.

**Build-Tool Maven:** Spotless, Checkstyle, PMD und SpotBugs sind ausgereifte Maven-Plugins, die
sich an `verify` binden lassen und den Build bei einem Verstoß abbrechen. Die Build-Logik bleibt
deklarativ in `pom.xml`.

**Frontend-Bibliotheken:** Es sind keine Fremdbibliotheken eingecheckt. Alle Versionen stehen als
Properties in `pom.xml`, Node und npm sind nicht nötig.

Mitteilungen gibt es auf dem iPhone nur in der installierten App, nicht im Safari-Tab. Die Frage
nach der Erlaubnis kommt beim ersten Start einer Wartezeit.

- htmx und Alpine.js kommen als WebJars und werden unter `/webjars/...` ausgeliefert.
- daisyUI kommt als WebJar. Der Build entpackt es für die Tailwind-Standalone-CLI, die
  `src/main/frontend/app.css` zu `static/css/app.css` im JAR übersetzt.
- Tailwind-CLI und Motion (für Motion gibt es kein WebJar) lädt der Build in fester Version und
  prüft die SHA-256-Prüfsumme. Bei einem Versionswechsel muss die Prüfsumme in `pom.xml` mit
  angepasst werden.

**Statische Prüfungen** (Konfiguration in `config/`):

- Spotless mit google-java-format
- Checkstyle mit den Google-Checks
- PMD mit allen Kategorien, kognitive Komplexität höchstens 10, höchstens 30 Anweisungen pro Methode,
  Copy-Paste-Erkennung
- SpotBugs auf höchster Stufe einschließlich FindSecBugs
- ArchUnit (`ArchitectureTest`): Pakete nach Fachlichkeit, keine Zyklen, keine Feldinjektion
- Spring Modulith (`ModuleStructureTest`): Ein Modul darf nur die öffentliche Schicht eines anderen
  nutzen, nicht dessen Interna. Jedes Modul ist ein Paket unter `de.realap.questlog` mit einer
  `package-info.java`. Alles in einem Unterpaket ist intern. `login` und `version` sind Querschnitt
  und offen. Der Test schreibt eine Übersicht der Module nach `docs/module/`.

## Pipeline

`.github/workflows/pipeline.yml` läuft bei jedem Pull Request und bei jedem Push auf `main`:

1. **Build und Tests:** Build, alle Tests, danach die statischen Prüfungen
2. **Smoke-Test:** baut das Image aus dem `Dockerfile` und startet die echte `docker-compose.yml`
   mit Testwerten. Danach fragt er Health-Endpunkt, Login-Seite und Manifest ab.
3. **Deploy:** nur auf `main` und nur, wenn alles grün ist. Ruft den Deploy-Webhook von Coolify auf,
   und Coolify baut und deployt neu.

## Einrichtung in Coolify

Einmalig, von Hand.

1. **Ressource anlegen:** Projekt `Questlog` → *New Resource* → *Private Repository (with GitHub App)*
   bzw. *Public Repository* → Repository `realAP/questlog`, Branch `main`.
2. **Build Pack:** *Docker Compose*, Pfad `/docker-compose.yml`.
3. **Domain:** beim Service `app` die Domain mit Container-Port eintragen, z. B.
   `https://questlog.example.de:8080`. Coolify routet über Traefik auf Port 8080 und stellt das
   Zertifikat aus.
4. **Umgebungsvariablen** (*Environment Variables*):

   | Variable                   | Inhalt                                                    |
   |----------------------------|-----------------------------------------------------------|
   | `QUESTLOG_DB_PASSWORD`     | Datenbank-Passwort, z. B. `openssl rand -base64 24`       |
   | `QUESTLOG_USERNAME`        | Benutzername für die Anmeldung                            |
   | `QUESTLOG_PASSWORD`        | Passwort für die Anmeldung                                |
   | `QUESTLOG_REMEMBER_ME_KEY` | Schlüssel für das Remember-me-Cookie, `openssl rand -base64 32` |
   | `QUESTLOG_VAPID_PUBLIC_KEY`  | Web Push, öffentlicher Schlüssel (siehe unten)          |
   | `QUESTLOG_VAPID_PRIVATE_KEY` | Web Push, privater Schlüssel (siehe unten)              |
   | `QUESTLOG_VAPID_SUBJECT`     | Web Push, Kontakt: die eigene Domain, z. B. `https://questlog.example.de` |
   | `QUESTLOG_READLATER_TOKEN`   | Read Later: Token für den Apple-Kurzbefehl, `openssl rand -base64 32`. Ohne nimmt `/api/readlater` nichts an. |
   | `QUESTLOG_MOSS_API_KEY`      | Vorlesen: API-Schlüssel von MOSS (platform.moss.cn). Ohne bleibt Vorlesen aus; Aufträge warten. |
   | `QUESTLOG_MOSS_PREIS`        | Vorlesen: was 10.000 Eingabezeichen kosten, in Euro. Standard `0.024` (MOSS: CNY 0,20). Nur fürs Anzeigen unter „Verbrauch“. |
   | `QUESTLOG_MOSS_MAX_ZEICHEN`  | Vorlesen: wie viele Zeichen in einen MOSS-Auftrag passen, Standard `8000`. Längere Artikel gehen stückweise hin, die Teile werden danach zu einer Datei zusammengefügt (braucht ffmpeg). |
   | `ANTHROPIC_API_KEY`          | KI-Container (Prototyp): Schlüssel aus der Anthropic-Console. Ohne ihn oder das Token unten bekommt kein Eintrag Artikeltext und Lesezeit. |
   | `CLAUDE_CODE_OAUTH_TOKEN`    | Statt des Schlüssels: Token aus `claude setup-token`, ausgeführt auf einem Rechner ohne Sandbox-Proxy – aus einer Sandbox heraus entsteht kein gültiges Token. |
   | `QUESTLOG_LOG_LEVEL`         | Wie viel die App ins Log schreibt, Standard `INFO` (eine Zeile je Schritt). Für die Fehlersuche `DEBUG`. |
   | `KI_DEBUG`                   | Nur am KI-Container: `1` schreibt zusätzlich Claudes Antwort ins Log. |

   Ändert sich das Passwort oder der Remember-me-Schlüssel, müssen sich alle Geräte neu anmelden.
   Ohne die drei VAPID-Variablen läuft die App, nur ohne Mitteilungen. Das Schlüsselpaar einmal
   erzeugen:

   ```bash
   openssl ecparam -name prime256v1 -genkey -noout -out vapid.pem
   openssl ec -in vapid.pem -pubout -outform DER | tail -c 65 | base64 | tr '/+' '_-' | tr -d '=\n'; echo   # PUBLIC
   openssl ec -in vapid.pem -outform DER | tail -c +8 | head -c 32 | base64 | tr '/+' '_-' | tr -d '=\n'; echo  # PRIVATE
   rm vapid.pem
   ```

   Ein neues Schlüsselpaar macht bestehende Abos ungültig; die App fragt dann beim nächsten Start
   einer Wartezeit neu an.
5. **Auto-Deploy abschalten:** in den Einstellungen der Ressource *Auto Deploy* deaktivieren. Sonst
   deployt Coolify bei jedem Push auch ohne grüne Pipeline.
6. **Deploy-Webhook:** in der Ressource unter *Webhooks* die *Deploy Webhook*-URL kopieren.
7. **API-Token:** *Keys & Tokens* → *API Tokens* → neues Token mit Recht *deploy* anlegen.
8. **GitHub-Secrets** hinterlegen:

   ```bash
   gh secret set COOLIFY_WEBHOOK --repo realAP/questlog   # URL aus Schritt 6
   gh secret set COOLIFY_TOKEN   --repo realAP/questlog   # Token aus Schritt 7
   ```

9. **Erstes Deployment** in Coolify einmal manuell starten. Danach deployt nur noch die Pipeline.

## Branch Protection

Auf `main` ist kein direkter Push erlaubt. Änderungen laufen über Pull Requests, und die Jobs
*Build und Tests* und *Smoke-Test* müssen grün sein. Die Regel gilt auch für Admins, damit auch ein
KI-Agent nichts ungeprüft auf `main` bringt. Prüfen unter *Settings → Branches* oder per
`gh api repos/realAP/questlog/branches/main/protection`.

## Read Later: Links von außen speichern

Die Seite *Read Later → Teilen einrichten* (`/read-later/teilen`) erklärt beides noch einmal mit
der richtigen Adresse.

- **Firefox:** Den Knopf „In Read Later“ von dieser Seite in die Lesezeichen-Symbolleiste ziehen.
  Ein Klick öffnet ein kleines Fenster der App, das die offene Seite speichert und sich schließt.
  Es braucht kein Token, weil das Fenster die Anmeldung der App nutzt.
- **iPhone, Apple-Kurzbefehl im Teilen-Menü:** „Im Share-Sheet anzeigen“, Eingabe URLs und
  Safari-Webseiten. Aktion *Inhalte von URL abrufen* mit `https://<domain>/api/readlater`,
  Methode POST, Header `Authorization: Bearer <QUESTLOG_READLATER_TOKEN>`, Anfragetext JSON mit
  dem Feld `url` = Kurzbefehleingabe. Danach *Mitteilung zeigen* mit dem Wert `message` aus der
  Antwort.

Antworten der API: `201` neu gespeichert, `200` schon vorhanden, `400` kein Link, `401` Token
falsch oder fehlt. Titel und Hacker-News-Thread kommen danach im Hintergrund; dafür braucht der
Server ausgehenden Zugriff auf die gespeicherten Seiten und auf `hn.algolia.com`.

## Auf dem iPhone installieren

Die Domain in Safari öffnen → Teilen → *Zum Home-Bildschirm*. Nach der ersten Anmeldung bleibt die
App acht Wochen angemeldet; jede Nutzung verlängert das nicht, nach Ablauf ist eine neue Anmeldung
nötig.
