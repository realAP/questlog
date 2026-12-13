# KI-Dienst für Questlog (Idee, noch zu verfeinern)

Meilenstein: „Phase 4: [KI] KI-Dienst und Anreicherung“ (Etappe 1 #71, Etappe 2 #77). Stand 2026-12-13, nach Angaben von AP.

## Ziel

Eine eigene Phase nur für das Thema KI. Es gibt einen eigenen KI-Dienst, den mehrere Clients nutzen können. Read Later ist der erste Client, weitere Dienste sollen folgen.

## Aufbau

```
Questlog (Client)  ──Secret──▶  Wächter (kleines Spring-Boot-Backend)  ──▶  Firewall  ──▶  KI-Dienst in Sandbox
                                 stellt Secrets aus, prüft sie                             anderer Host, ein Port nach außen
```

- **KI-Dienst:** läuft auf einem anderen Host in einer Sandbox. Nach außen ist genau ein Port offen.
- **Firewall:** liegt vor diesem Port.
- **Wächter:** ein kleines Spring-Boot-Backend, das die Firewall bewacht. Er stellt Secrets für Clients aus. Ein Client muss sein Secret vorzeigen, sonst kommt er nicht durch.
- **Endpunkt:** Es gibt einen Endpunkt, über den die Dienste angesprochen werden.

## Wo der Code liegt

Der Client-Teil gehört zu Questlog. Vorerst kommt auch das Feature selbst (Wächter, Dienst-Anbindung) in dieses Repository, weil Questlog es zuerst braucht. Später wird es ein eigenes Projekt. Deshalb muss es von Anfang an sauber getrennt sein, als eigenes Modul ohne Abhängigkeiten zum Rest von Questlog.

## Offene Fragen

1. **Prompt** (#75): Ist der Prompt im Dienst hinterlegt, und der Client nennt nur die Aufgabe (z. B. `zusammenfassen`) und schickt die Daten? Oder schickt der Client den Prompt selbst mit? Eine Mischform ginge auch: Vorlagen im Dienst, der Client füllt Platzhalter.
2. **Rolle des Wächters** (#73): Steht er im Weg jeder Anfrage und leitet weiter (Reverse Proxy)? Oder stellt er nur Secrets aus, und der Dienst prüft sie selbst? Öffnet er die Firewall pro Client, z. B. für dessen IP-Adresse?
3. **Secrets:** Wie werden sie ausgestellt (von Hand durch AP, per Admin-Seite)? Laufen sie ab, kann man sie widerrufen? Eins pro Client oder pro Dienst?
4. **Welches LLM** läuft im Dienst: ein lokales Modell oder eine externe API?
5. **Host und Sandbox:** Welcher Host, welche Art von Sandbox (Docker, VM)? Bereitstellung wie Questlog über Coolify?
6. **Asynchron:** Antwortet der Dienst sofort, oder kommt das Ergebnis später (Warteschlange, Rückruf)? Für die Anreicherung von Read Later reicht asynchron.
7. **Trennung:** Gleiches Repository als eigenes Maven-Modul oder eigener Ordner mit eigenem Build?

## Erste Clients

- Read Later: Zusammenfassung, Teaser, Lesedauer, Komplexität (#69), Kategorisierung (#70)
- Später möglich: Analyse-Modus für Trends auf Hacker News (#66)
