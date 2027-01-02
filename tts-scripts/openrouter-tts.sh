#!/usr/bin/env bash
# Text-Datei -> MP3 über OpenRouter (ein Schlüssel, viele Stimmen-Modelle).
# Doku: https://openrouter.ai/docs/guides/overview/multimodal/tts  (Abschnitt "Async Speech Jobs")
#
#   ./openrouter-tts.sh voxtral text.txt [ausgabe.mp3]     ein Modell, siehe Liste unten
#   ./openrouter-tts.sh all text.txt                       alle Modelle zum Vergleichen
#   ./openrouter-tts.sh liste                              Modelle, Stimmen und Preise zeigen
#   VOICE=... PREIS=15 ./openrouter-tts.sh fish-audio/s3-pro text.txt    jedes andere Modell
#
#   CHUNK=1500  Zeichen je Stück, Schnitt nur am Absatz      YES=1  ohne Kosten-Rückfrage
#   NUR="voxtral chatterbox"  schränkt "all" ein
#
# Jedes Stück ist ein Async-Auftrag. Seine Nummer wird sofort gespeichert, das Audio liegt 24 h bei
# OpenRouter. Nach einem Abbruch denselben Befehl noch einmal starten: Fertige Stücke bleiben,
# laufende Aufträge werden abgeholt, beides ohne neue Kosten.
set -euo pipefail
API_BASE="${API_BASE:-https://openrouter.ai/api/v1}"
CHUNK="${CHUNK:-1500}"
die() { echo "Fehler: $*" >&2; exit 1; }

for c in curl jq ffmpeg; do command -v "$c" >/dev/null || die "$c fehlt"; done
[[ "${1:-}" == liste ]] || [[ $# -ge 2 && -s "$2" ]] || die "Nutzung: $0 all|liste|<name>|<modell-id> <textdatei> [ausgabe.mp3]"
[[ -n "${OPENROUTER_API_KEY:-}" || "${1:-}" == liste ]] || die "OPENROUTER_API_KEY ist nicht gesetzt"
[[ "$CHUNK" =~ ^[1-9][0-9]*$ ]] || die "CHUNK muss eine Zahl über 0 sein"

# Name, Modell, Stimme, PREIS (US-Dollar je 1 Mio. Zeichen, nur für die Schätzung), Bemerkung.
# Qwen rechnet nach Tokens ab, grob 3,2 je Mio. Zeichen. Preise vom 02.01.2027, Stand selbst prüfen:
#   curl -s https://openrouter.ai/api/v1/models?output_modalities=speech | jq '.data[]|{id,pricing}'
PRESETS="
voxtral    |mistralai/voxtral-mini-tts-3-1  |voice_481                        |13 |Heidi, läuft erprobt
chatterbox |resembleai/chatterbox-multilingual|default                        |1  |23 Sprachen, eine Stimme
fish-free  |fish-audio/s3-pro:free          |                                 |0  |gratis, Deutsch ungewiss
fish-drama |fish-audio/drama-3              |                                 |10 |keine feste dt. Stimme
mai        |microsoft/mai-voice-2.1-flash   |de-DE-Harper:MAI-Voice-2.1-Flash |15 |4 echte dt. Stimmen
inworld    |inworld/inworld-tts-2-flash     |Heidi                            |15 |499 Stimmen
qwen       |qwen/qwen-audio-3.1-tts-flash   |qwen-audio-3.1-tts-flash-lerche_de|3.2|lieferte schon mal nichts
"
feld() { awk -F'|' -v n="$1" -v f="$2" '$1 ~ "^"n" *$" {gsub(/^ +| +$/,"",$f); print $f}' <<< "$PRESETS"; }
namen() { awk -F'|' 'NF>1 {gsub(/ /,"",$1); print $1}' <<< "$PRESETS"; }

if [[ "$1" == liste ]]; then
  awk -F'|' 'NF>1 {printf "%-11s %-34s %-33s %4s $/Mio.  %s\n",$1,$2,$3,$4,$5}' <<< "$PRESETS"
  exit 0
fi

# "all": jedes Modell einzeln, damit ein Ausfall die anderen nicht mitreißt.
if [[ "$1" == all ]]; then
  zeichen=$(wc -m < "$2"); liste="${NUR:-$(namen)}"; summe=0
  echo "Vergleich mit $(basename "$2"), $zeichen Zeichen:" >&2
  for name in $liste; do
    pr=$(feld "$name" 4); [[ -n "$pr" ]] || die "Unbekanntes Modell: $name"
    summe=$(awk -v s="$summe" -v c="$zeichen" -v p="$pr" 'BEGIN{print s + c*p/1000000}')
    printf '  %-11s %-34s %s\n' "$name" "$(feld "$name" 2)" "$(awk -v c="$zeichen" -v p="$pr" 'BEGIN{printf "%.2f US-Cent", c*p/10000}')" >&2
  done
  echo "Zusammen grob $(awk -v s="$summe" 'BEGIN{printf "%.2f", s*100}') US-Cent. Schon erzeugte Stücke kosten nichts mehr." >&2
  if [[ "${YES:-0}" != 1 ]]; then
    read -r -p "Alle erzeugen? [j/N] " answer
    [[ "$answer" =~ ^[jJyY]$ ]] || die "Abgebrochen"
  fi
  fehler=0
  for name in $liste; do
    echo "=== $name" >&2
    YES=1 "$0" "$name" "$2" || { echo "$name ist gescheitert, weiter mit dem nächsten." >&2; fehler=1; }
  done
  echo "Fertig. Zum Anhören: ${2%.*}-*.mp3" >&2
  exit $fehler
fi

if [[ "$1" == */* ]]; then
  model="$1"; voice=""; price=""
else
  model=$(feld "$1" 2); [[ -n "$model" ]] || die "Unbekanntes Modell: $1 (siehe $0 liste)"
  voice=$(feld "$1" 3); price=$(feld "$1" 4)
fi
voice="${VOICE:-$voice}"; price="${PREIS:-$price}"
input="$2"; output="${3:-${input%.*}-${1##*/}.mp3}"

# ---- Text in Stücke teilen; der Ordner hängt an Text und Einstellungen ----
hash=$( { echo "$model|$voice|$CHUNK"; cat "$input"; } | sha256sum | cut -c1-12)
dir="$(dirname "$input")/.$(basename "$input").or-$hash"
mkdir -p "$dir"
n=0; piece=""
flush() { [[ -z "$piece" ]] || { n=$((n + 1)); printf '%s' "$piece" > "$dir/$(printf '%03d' "$n").txt"; piece=""; }; }
while IFS= read -r line || [[ -n "$line" ]]; do
  [[ "$line" =~ [^[:space:]] ]] || continue
  [[ -z "$piece" || $((${#piece} + ${#line} + 2)) -le $CHUNK ]] || flush
  piece+="${piece:+$'\n\n'}$line"   # ein einzelner Absatz über CHUNK bleibt ganz
done < "$input"
flush
[[ $n -gt 0 ]] || die "Kein Text in $input"

# ---- Kosten ----
open=0
for ((i = 1; i <= n; i++)); do
  p="$dir/$(printf '%03d' "$i")"
  [[ -s "$p.mp3" || -s "$p.job" ]] || open=$((open + $(wc -m < "$p.txt")))
done
if [[ $open -gt 0 ]]; then
  echo "$model, Stimme ${voice:-Standard}: $n Stücke, neu zu bezahlen $open Zeichen, $(
    [[ -n "$price" ]] && awk -v c="$open" -v p="$price" 'BEGIN{printf "grob %.1f US-Cent", c*p/10000}' || echo "Preis unbekannt")" >&2
  if [[ "${YES:-0}" != 1 ]]; then
    read -r -p "Fortfahren? [j/N] " answer
    [[ "$answer" =~ ^[jJyY]$ ]] || die "Abgebrochen"
  fi
fi

# api METHODE PFAD ZIELDATEI [curl-Optionen]: HTTP-Code in $code, 000 heißt keine Antwort
api() {
  local method="$1" path="$2" out="$3"; shift 3
  code=$(curl -sS --connect-timeout 15 --max-time 60 -X "$method" -o "$out" -w '%{http_code}' \
    -H "Authorization: Bearer $OPENROUTER_API_KEY" "$@" "$API_BASE$path") || code=000
}

# ---- Stück für Stück: abschicken, abfragen, laden ----
: > "$dir/liste.txt"
for ((i = 1; i <= n; i++)); do
  part=$(printf '%03d' "$i"); p="$dir/$part"
  if [[ ! -s "$p.mp3" ]]; then
    if [[ ! -s "$p.job" ]]; then
      echo "Stück $i von $n ($(wc -m < "$p.txt") Zeichen) geht raus ..." >&2
      jq -n --rawfile t "$p.txt" --arg m "$model" --arg v "$voice" \
        '{model: $m, input: $t, response_format: "mp3"} + (if $v != "" then {voice: $v} else {} end)' > "$p.req"
      # Nie von selbst noch einmal schicken: Der Auftrag könnte angekommen und bezahlt sein.
      api POST /audio/speech/jobs "$p.json" -H "Content-Type: application/json" --data-binary "@$p.req"
      [[ "$code" != 000 ]] || die "Keine Antwort beim Abschicken von Stück $i, womöglich schon bezahlt (openrouter.ai/activity)"
      [[ "$code" =~ ^20[0-9]$ ]] || die "HTTP $code bei Stück $i: $(head -c 500 "$p.json")"
      jq -er '.id' "$p.json" > "$p.job" || { rm -f "$p.job"; die "Antwort ohne Auftragsnummer: $(head -c 500 "$p.json")"; }
    else
      echo "Stück $i von $n: hole den gemerkten Auftrag ab ..." >&2
    fi

    url=""
    for _ in $(seq 1 320); do       # Aufträge bricht OpenRouter nach 15 Minuten selbst ab
      api GET "/audio/speech/jobs/$(cat "$p.job")" "$p.json"
      case "$code" in
        200) ;;
        000|429|5??) sleep 3; continue ;;   # Abfragen kosten nichts
        404) rm -f "$p.job"; die "Auftrag zu Stück $i gibt es nicht mehr. Neustart schickt es neu (kostet erneut)." ;;
        *) die "HTTP $code beim Abfragen von Stück $i: $(head -c 500 "$p.json")" ;;
      esac
      case "$(jq -r '.status // empty' "$p.json")" in
        completed) url=$(jq -r '.url // empty' "$p.json"); break ;;
        failed) rm -f "$p.job"; die "Stück $i gescheitert: $(head -c 500 "$p.json")" ;;
      esac
      sleep 3
    done
    [[ -n "$url" ]] || die "Stück $i ist noch nicht fertig. Später noch einmal starten, kostet nichts neu."
    jq -r '.usage.cost // 0' "$p.json" > "$p.cost"

    ok=0
    for _ in 1 2 3 4 5; do
      curl -sS -f -L --connect-timeout 15 --speed-limit 1 --speed-time 30 -o "$p.tmp" "$url" && { ok=1; break; }
      sleep 3
    done
    [[ $ok -eq 1 && -s "$p.tmp" ]] || die "Download von Stück $i gescheitert. Noch einmal starten, kostet nichts neu."
    # Normal sind rund 16 Zeichen je Sekunde. Über 40 fehlt Audio, auch wenn der Auftrag "completed" meldet.
    secs=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$p.tmp" 2>/dev/null || echo 0)
    awk -v s="${secs:-0}" -v c="$(wc -m < "$p.txt")" 'BEGIN {exit !(s * 40 >= c)}' \
      || { rm -f "$p.job"; die "Stück $i: nur $secs Sekunden Audio, das Modell hat (fast) nichts geliefert, berechnet $(cat "$p.cost") US-Dollar"; }
    mv "$p.tmp" "$p.mp3"; rm -f "$p.req" "$p.json"
  fi
  echo "file '$part.mp3'" >> "$dir/liste.txt"
done

ffmpeg -hide_banner -loglevel error -y -f concat -safe 0 -i "$dir/liste.txt" -c copy "$output" \
  || die "Zusammenfügen fehlgeschlagen, die Stücke liegen in $dir"
cat "$dir"/*.cost | awk -v s="$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$output")" -v f="$output" '
  {c += $1} END {printf "Fertig: %s, %.1f Minuten, berechnet %.2f US-Cent (%.2f je Minute)\n", f, s/60, c*100, c*100/(s/60)}' >&2
