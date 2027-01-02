#!/usr/bin/env bash
# Text-Datei -> Audio (mp3/wav/flac/...) über die MOSS TTS Cloud-API
# Doku: https://platform.moss.cn/en/docs/reference/speech
#
# Nutzung:
#   ./moss-tts.sh text.txt                 -> text.mp3
#   ./moss-tts.sh text.txt ausgabe.wav     -> Wunschformat; gespeichert wird, was die API liefert
#   ./moss-tts.sh --voices                 -> verfügbare voice_ids auflisten
#
# Überschreibbar per Umgebungsvariable, z.B.:
#   VOICE_ID=... MODEL=moss-tts-2.0-flash-preview LANGUAGE=English ./moss-tts.sh text.txt
#   ASYNC=0 ./moss-tts.sh text.txt        -> direkt statt asynchron (nur kurze Texte)
#   CHUNK=1500 ./moss-tts.sh text.txt     -> in Stücken bis 1500 Zeichen sprechen (Schnitt nur am Absatz), eine MP3
#   YES=1 ./moss-tts.sh text.txt          -> ohne Kosten-Rückfrage
#   MP3=0 ./moss-tts.sh text.txt          -> WAV so lassen, wie die API sie liefert
#   KEEP_WAV=1 ./moss-tts.sh text.txt     -> MP3 erzeugen, WAV zusätzlich behalten
#
# Nur asynchron: Bricht ein Lauf nach dem Bezahlen ab (Netz, Strg+C), einfach dasselbe nochmal starten:
# das Skript merkt sich den Auftrag (.text.txt.moss-task) und holt ihn ohne neue Kosten ab.
#
# ============================================================================
# NOTES FOR AI / MAINTAINERS – why this script is "so complex" (as of 2026-12-19)
# ============================================================================
# Do NOT simplify away the retry/timeout/resume logic without re-testing the network.
#
# 1) Network: *.mosi.cn sits behind Alibaba Cloud CDN (ESA). Unreliable.
#    - api.mosi.cn and img.mosi.cn (audio download) resolve to the Alibaba edge node
#      43.109.179.x (response headers: "Server: ESA", "via: ens-cache... de14" = edge in Germany).
#    - Symptom: ~10-50 % of connections hang during TCP/TLS setup or mid-transfer for
#      15-91 s, then die (curl 28 timeout, 35 "connection reset", 56 "unexpected eof").
#      Successful requests are fast (<2 s).
#    - Measured 10x each: huggingface/github/google/cloudflare 10/10 ok;
#      api.mosi.cn 6-9/10; www.alibabacloud.com (same 43.109.179.x node) 7/10.
#      => Problem is the Alibaba CDN node / route, NOT the user's internet and NOT MOSS logic.
#    - Ruled out: Alibaba bot-protection cookies (acw_tc, cdn_sec_tc) – sending them made
#      no difference; pacing requests 10 s apart made no difference.
#
# 2) API behaviour (POST /v1/audio/speech):
#    - Synchronous call for long text (~14k chars) takes >100 s -> CDN returns HTTP 524,
#      BUT the request is still billed (credits lost, no task id to recover). => async where possible:
#      async=true + delivery_method=url, then poll GET /v1/audio/tasks/{id}, then download url.
#    - 2026-12-31: pro fails server-side with error_code 14001 ("inference request failed"), on both
#      api.mosi.cn and api.moss.cn, async (206-1679 chars, also dated snapshot and
#      text_normalization_mode=basic) AND synchronously (HTTP 502). Not caused by async or length;
#      flash works. Non-streaming 2.0 input is now capped at 5000 characters (HTTP 400).
#    - Async result ignored response_format=mp3 and returned WAV (48 kHz, stereo, 16 bit,
#      ~11.5 MB/min). Docs: for async the task result's response_format is authoritative.
#      => detect format from file magic bytes, then convert WAV -> MP3 (mono) with ffmpeg.
#    - Billing = input characters (wc -m matched exactly: 13812 chars -> 5.52 credits).
#      ~960 chars ≈ 1 min audio with moss-tts-2.0-pro-preview + German.
#    - Error body: {"error":{"code","type","message"},"trace_id"} – trace_id helps MOSS support.
#
# 3) Resulting design rules:
#    - POST is retried ONLY if TLS never completed (time_appconnect == 0): then the request
#      was provably not sent -> no double billing. Any other POST failure: stop.
#    - Every call has --connect-timeout/--max-time; polls are free and retried endlessly.
#    - Paid task id is persisted in ".<input>.moss-task" (keyed by sha256 of settings+text);
#      re-running the same command resumes it without paying again; file removed on success.
#    - Download: progress bar, abort if no data for 30 s (--speed-limit/--speed-time),
#      resume with -C -, up to 10 attempts; WAV completeness checked against RIFF header size.
# ============================================================================
#
# Jeder Lauf schreibt ein Debug-Log nach moss-tts.log (neben dem Skript; anderer Ort: LOG_FILE=...).
# Der API-Key wird dabei nie geloggt, der Text nur gekürzt.
set -euo pipefail

# ---- Konfiguration ---------------------------------------------------------
API_KEY="${MOSS_API_KEY:-HIER_DEIN_API_TOKEN}"
MODEL="${MODEL:-moss-tts-2.0-pro-preview}"
VOICE_ID="${VOICE_ID:-94aa4989-c7e9-5007-ae42-ab401823e6c9}"   # Beispiel-Stimme aus der Doku
LANGUAGE="${LANGUAGE:-German}"   # für pro-preview empfohlen; z.B. German, English, Chinese
API_BASE="${API_BASE:-https://api.moss.cn/v1}"   # neue Adresse laut Doku; alt: api.mosi.cn
EUR_PER_CNY="${EUR_PER_CNY:-0.14}"   # Wechselkurs, bei Bedarf anpassen
MP3_BITRATE="${MP3_BITRATE:-64k}"   # WAV wird danach in MP3 (Mono) umgewandelt; MP3=0 schaltet das ab
KEEP_WAV="${KEEP_WAV:-0}"           # 1 = Original-WAV nach dem Umwandeln behalten
ASYNC="${ASYNC:-1}"                 # 0 = direkt; bricht dann die Verbindung ab, ist der Auftrag bezahlt und weg
CHUNK="${CHUNK:-0}"                 # >0: Text stückeln, gegen wandernde Stimme bei langen Texten; 0 = am Stück
SYNC_WARN_CHARS=6000                # direkt: ab hier droht der CDN-Abbruch nach ~100 s (HTTP 524)
LOG_FILE="${LOG_FILE:-$(cd "$(dirname "$0")" && pwd)/moss-tts.log}"
# ----------------------------------------------------------------------------

# ---- Logging ---------------------------------------------------------------
log() { printf '%s [%s] %s\n' "$(date '+%F %T')" "$$" "$*" >> "$LOG_FILE"; }
log_block() {  # Überschrift + Dateiinhalt (gekürzt), eingerückt
  local title="$1" file="$2" max="${3:-3000}"
  log "$title"
  head -c "$max" "$file" | sed 's/^/    | /' >> "$LOG_FILE"
  [[ $(wc -c < "$file") -le $max ]] || echo "    | ... (gekürzt, $(wc -c < "$file") Bytes)" >> "$LOG_FILE"
  echo >> "$LOG_FILE"
}
resume_hint() {
  [[ -n "${task_id:-}" && -f "${state_file:-}" ]] || return 0
  echo "Der Auftrag ist bezahlt und gemerkt. Einfach nochmal starten, er wird ohne neue Kosten abgeholt." >&2
}
die() {
  log "FEHLER: $*"
  echo "Fehler: $*" >&2
  resume_hint
  echo "Details im Log: $LOG_FILE" >&2
  exit 1
}
trap 'echo >&2; log "Abbruch durch Strg+C"; resume_hint; exit 130' INT

log "==================== Start: $0 $* ===================="
log "System: $(uname -sr) | $(curl --version | head -1) | jq $(jq --version 2>/dev/null || echo fehlt)"
log "Model=$MODEL Voice=$VOICE_ID Language=$LANGUAGE API_BASE=$API_BASE"

command -v curl >/dev/null || die "curl fehlt"
command -v jq   >/dev/null || die "jq fehlt (z.B. 'sudo apt install jq')"
[[ "$API_KEY" != "HIER_DEIN_API_TOKEN" && -n "$API_KEY" ]] || die "API_KEY im Skript setzen (oder MOSS_API_KEY exportieren)"
log "API-Key gesetzt (Länge ${#API_KEY}, endet auf ...${API_KEY: -4})"

tmp=$(mktemp); hdr=$(mktemp); err=$(mktemp)
trap 'rm -f "$tmp" "$hdr" "$err"' EXIT

# API-Aufruf: api_call METHOD PFAD MAX_SEKUNDEN [JSON-BODY]
# Ergebnis: Body in $tmp, HTTP-Code in $HTTP_STATUS, curl-Exitcode in $CURL_RC,
# TLS_DONE=0 wenn der Verbindungsaufbau nie fertig wurde (=> Anfrage nicht gesendet)
api_call() {
  local method="$1" path="$2" max_time="$3" data="${4:-}" timing tls
  local args=(-sS -o "$tmp" -D "$hdr" -X "$method" -H "Authorization: Bearer $API_KEY"
              --connect-timeout 15 --max-time "$max_time"
              -w '%{http_code} ip=%{remote_ip} connect=%{time_connect}s tls=%{time_appconnect}s first_byte=%{time_starttransfer}s total=%{time_total}s')
  [[ -n "$data" ]] && args+=(-H "Content-Type: application/json" --data-binary "$data")
  : > "$tmp"; : > "$hdr"
  log ">>> $method $API_BASE$path"
  CURL_RC=0
  timing=$(curl "${args[@]}" "$API_BASE$path" 2>"$err") || CURL_RC=$?
  HTTP_STATUS="${timing%% *}"
  tls=$(sed -n 's/.* tls=\([0-9.]*\)s.*/\1/p' <<< "$timing")
  TLS_DONE=1; awk -v t="${tls:-0}" 'BEGIN{exit !(t == 0)}' && TLS_DONE=0
  log "<<< HTTP $HTTP_STATUS curl_rc=$CURL_RC ${timing#* }"
  [[ -s "$err" ]] && { log_block "curl stderr:" "$err"; cat "$err" >&2; }
  [[ -s "$hdr" ]] && log_block "Response-Header:" "$hdr" 2000
  [[ -s "$tmp" ]] && log_block "Response-Body:" "$tmp"
  return 0
}

# Fehlermeldung der API lesbar ausgeben
api_error() {
  local status="$1" msg
  msg=$(jq -r '.error | "\(.code // .error_code // .type): \(.message // .error_msg)\(if .internal_error_msg then " / \(.internal_error_msg)" else "" end)"' "$tmp" 2>/dev/null) || msg=$(head -c 500 "$tmp")
  trace=$(jq -r '.trace_id // empty' "$tmp" 2>/dev/null || true)
  die "HTTP $status – $msg${trace:+ (trace_id $trace – für den MOSS-Support)}"
}

if [[ "${1:-}" == "--voices" ]]; then
  api_call GET "/audio/voices?limit=150" 30
  [[ $CURL_RC -eq 0 ]] || die "Verbindung fehlgeschlagen (curl $CURL_RC)"
  [[ "$HTTP_STATUS" == 200 ]] || api_error "$HTTP_STATUS"
  jq -r '.data[] | "\(.id)\t\(.name // "")"' "$tmp"
  exit 0
fi

[[ $# -ge 1 ]] || die "Nutzung: $0 <textdatei> [ausgabe.mp3] | --voices"
input="$1"
[[ -f "$input" ]] || die "Datei nicht gefunden: $input"
output="${2:-${input%.*}.mp3}"

format="${output##*.}"
format="${format,,}"
case "$format" in
  mp3|wav|flac|aac|opus|pcm) ;;
  *) die "Unbekanntes Ausgabeformat '.$format' (erlaubt: mp3, wav, flac, aac, opus, pcm)" ;;
esac

[[ -s "$input" ]] || die "Datei ist leer: $input"

# JSON sicher bauen (Sonderzeichen, Umlaute, Zeilenumbrüche).
# Asynchron, wo das Modell es kann: lange Texte scheitern sonst am CDN-Timeout (HTTP 524).
payload=$(jq -n --rawfile text "$input" \
  --arg model "$MODEL" --arg voice "$VOICE_ID" --arg fmt "$format" --arg lang "$LANGUAGE" --arg async "$ASYNC" \
  '{model: $model, input: $text, voice_id: $voice, response_format: $fmt,
    delivery_method: "url"}
   + (if $async == "1" then {async: true} else {} end)
   + (if $lang != "" then {language: $lang} else {} end)')

# Gemerkter Auftrag: gleicher Text + gleiche Einstellungen => kein neuer (bezahlter) Request
state_file="$(dirname "$input")/.$(basename "$input").moss-task"
payload_hash=$( { printf '%s|%s|%s|%s\n' "$MODEL" "$VOICE_ID" "$LANGUAGE" "$format"; cat "$input"; } | sha256sum | cut -d' ' -f1)
task_id=""
if [[ -f "$state_file" ]]; then
  read -r saved_hash saved_id < "$state_file" || true
  if [[ "${saved_hash:-}" == "$payload_hash" && -n "${saved_id:-}" ]]; then
    task_id="$saved_id"
  else
    log "Gemerkter Auftrag passt nicht mehr zum Text/den Einstellungen, ignoriere ihn"
  fi
fi

[[ "$CHUNK" =~ ^[0-9]+$ ]] || die "CHUNK muss eine Zahl sein"
[[ $CHUNK -eq 0 ]] || task_id=""   # gestückelt merkt sich jedes Stück seinen eigenen Auftrag

# ---- Kosten (Stand Preisliste platform.moss.cn/en/pricing; 20 Credits = 1 CNY) ----
case "$MODEL" in
  moss-tts-2.0-flash-preview*|moss-tts-2.0-pro-preview*) credits_per_10k=4 ;;
  moss-tts-1.5-flash*|moss-tts-1.0-pro*|moss-ttsd-1.0*)  credits_per_10k=40 ;;
  *) credits_per_10k="" ;;
esac
cost() { awk -v c="$1" -v p="$credits_per_10k" -v r="$EUR_PER_CNY" 'BEGIN{
  cr=c*p/10000; cny=cr/20; eur=cny*r
  if (eur < 1) printf "%.2f Credits (≈ %.3f CNY ≈ %.2f Cent)", cr, cny, eur*100
  else         printf "%.2f Credits (≈ %.2f CNY ≈ %.2f €)", cr, cny, eur}'; }

chars=$(wc -m < "$input")
log "Eingabe: $input ($chars Zeichen, $(wc -c < "$input") Bytes) -> $output"
if [[ -n "$task_id" ]]; then
  :  # bestehender Auftrag: schon bezahlt, keine Schätzung nötig
elif [[ -n "$credits_per_10k" ]]; then
  echo "Text: $chars Zeichen, Modell $MODEL ($credits_per_10k Credits / 10K Zeichen)" >&2
  echo "Geschätzte Kosten: $(cost "$chars")" >&2
  log "Geschätzte Kosten: $(cost "$chars")"
else
  echo "Hinweis: kein Preis für Modell '$MODEL' hinterlegt – Kosten unbekannt" >&2
fi
if [[ -z "$task_id" && "$ASYNC" != 1 && $chars -gt $SYNC_WARN_CHARS ]]; then
  echo "Achtung: $chars Zeichen ohne async. Dauert es über ~100 s, bricht MOSS ab, berechnet es aber trotzdem." >&2
fi
# Bei interaktivem Aufruf nachfragen (überspringen mit YES=1)
if [[ -z "$task_id" && -t 0 && "${YES:-0}" != 1 ]]; then
  read -r -p "Fortfahren? [j/N] " answer
  [[ "$answer" =~ ^[jJyY]$ ]] || die "Abgebrochen durch Nutzer"
fi

# ---- Gestückelt: jedes Stück ist ein eigener Lauf dieses Skripts, danach wird zusammengefügt ----
if [[ $CHUNK -gt 0 && $chars -gt $CHUNK ]]; then
  command -v ffmpeg >/dev/null || die "Zum Zusammenfügen fehlt ffmpeg"
  # Ordner hängt an Text + Einstellungen: nach einem Abbruch werden fertige Stücke nicht neu bezahlt
  dir="$(dirname "$input")/.$(basename "$input").${payload_hash:0:12}-$CHUNK"
  mkdir -p "$dir"
  n=0; piece=""
  flush() { [[ -z "$piece" ]] || { n=$((n + 1)); printf '%s' "$piece" > "$dir/$(printf '%03d' "$n").txt"; piece=""; }; }
  while IFS= read -r line || [[ -n "$line" ]]; do
    [[ "$line" =~ [^[:space:]] ]] || continue
    [[ -z "$piece" || $((${#piece} + ${#line} + 2)) -le $CHUNK ]] || flush
    piece+="${piece:+$'\n\n'}$line"   # ein einzelner Absatz über CHUNK bleibt ganz
  done < "$input"
  flush
  : > "$dir/liste.txt"
  for ((i = 1; i <= n; i++)); do
    part=$(printf '%03d' "$i")
    echo "== Stück $i von $n ($(wc -m < "$dir/$part.txt") Zeichen)" >&2
    [[ -s "$dir/$part.mp3" ]] || CHUNK=0 YES=1 MP3=1 "$0" "$dir/$part.txt" "$dir/$part.mp3" \
      || die "Stück $i gescheitert. Nochmal starten: fertige Stücke werden nicht neu bezahlt."
    [[ -s "$dir/$part.mp3" ]] || die "Stück $i ist keine MP3 geworden, siehe $dir"
    echo "file '$part.mp3'" >> "$dir/liste.txt"
  done
  output="${output%.*}.mp3"
  ffmpeg -hide_banner -loglevel error -y -f concat -safe 0 -i "$dir/liste.txt" -c copy "$output" \
    || die "Zusammenfügen fehlgeschlagen, die Stücke liegen in $dir"
  log "Fertig: $output aus $n Stücken"
  echo "Fertig: $output aus $n Stücken (Einzelteile: $dir)" >&2
  exit 0
fi

url=""
if [[ -n "$task_id" ]]; then
  echo "Bereits bezahlter Auftrag gefunden – hole ihn ab (keine neuen Kosten) ..." >&2
  log "Fortsetzen von gemerktem Auftrag $task_id (kein neuer Request)"
else
  log "Request-Payload (Text gekürzt): $(jq -c '.input |= (.[0:80] + "…")' <<< "$payload")"
  if [[ "$ASYNC" == 1 ]]; then
    echo "Sende an $MODEL (asynchron) ..." >&2; post_max=60
  else
    echo "Sende an $MODEL (direkt, die Antwort kommt erst, wenn das Audio fertig ist) ..." >&2; post_max=180
  fi
  # Neuer Versuch nur, wenn der TLS-Verbindungsaufbau nie fertig wurde:
  # dann wurde die Anfrage nicht gesendet, also auch nichts abgerechnet.
  for attempt in 1 2 3 4 5; do
    api_call POST "/audio/speech" "$post_max" "$payload"
    [[ $CURL_RC -eq 0 ]] && break
    if [[ $TLS_DONE -eq 0 && $attempt -lt 5 ]]; then
      echo "  Verbindungsaufbau fehlgeschlagen (curl $CURL_RC), neuer Versuch in $((attempt * 5)) s ..." >&2
      log "Verbindungsaufbau fehlgeschlagen (Versuch $attempt), Anfrage nicht gesendet, warte $((attempt * 5)) s"
      sleep $((attempt * 5))
    else
      die "Verbindung fehlgeschlagen (curl $CURL_RC). Anfrage evtl. schon angekommen – bitte Guthaben/Aufträge prüfen, bevor du es erneut versuchst."
    fi
  done
  [[ "$HTTP_STATUS" =~ ^20[0-9]$ ]] || api_error "$HTTP_STATUS"

  task_id=$(jq -r '.id // .task_id // empty' "$tmp" 2>/dev/null || true)
  url=$(jq -r '.url // empty' "$tmp" 2>/dev/null || true)
  [[ -n "$task_id" || -n "$url" ]] || die "Unerwartete Antwort: $(head -c 500 "$tmp")"
  log "Auftrag: id=${task_id:-?} url_sofort=${url:+ja}"
  [[ -n "$task_id" && -z "$url" ]] && echo "$payload_hash $task_id" > "$state_file"
fi

# Auf Fertigstellung warten (max. ~30 Minuten)
if [[ -z "$url" ]]; then
  echo "Warte auf Auftrag $task_id ..." >&2
  for _ in $(seq 1 360); do
    # Abfragen sind kostenlos: bei Netz- oder Serverfehlern einfach weiter versuchen
    api_call GET "/audio/tasks/$task_id" 20
    if [[ $CURL_RC -ne 0 || "$HTTP_STATUS" =~ ^(5..|429)$ ]]; then
      echo "  Abfrage fehlgeschlagen (curl $CURL_RC, HTTP $HTTP_STATUS), versuche weiter ..." >&2
      sleep 5; continue
    fi
    if [[ "$HTTP_STATUS" != 200 ]]; then
      [[ "$HTTP_STATUS" == 404 ]] && rm -f "$state_file"   # Auftrag existiert nicht mehr
      api_error "$HTTP_STATUS (Auftrag $task_id)"
    fi
    state=$(jq -r '.status // empty' "$tmp" 2>/dev/null || true)
    case "$state" in
      SUCCESS) url=$(jq -r '.url // empty' "$tmp"); break ;;
      FAILED)  rm -f "$state_file"; api_error "FAILED (Auftrag $task_id)" ;;
      *)       echo "  Status: ${state:-?}" >&2
               sleep "$(jq -r '.retry_after // 5' "$tmp" 2>/dev/null || echo 5)" ;;
    esac
  done
  [[ -n "$url" ]] || die "Kein Ergebnis nach Wartezeit – Auftrag $task_id später prüfen"
fi

billed=$(jq -r '.usage.input_characters // empty' "$tmp" 2>/dev/null || true)
api_format=$(jq -r '.response_format // empty' "$tmp" 2>/dev/null || true)
log "Abgerechnete Zeichen laut API: ${billed:-unbekannt}"

echo "Lade Audio herunter (Fortschritt unten; hängt es 30 s ohne Daten, wird neu verbunden und fortgesetzt) ..." >&2
log ">>> GET (Download) $url"
: > "$tmp"
dl_rc=1
for attempt in 1 2 3 4 5 6 7 8 9 10; do
  dl_rc=0
  # -C - : dort weitermachen, wo der letzte Versuch aufgehört hat
  dl_info=$(curl -f -# -C - --connect-timeout 15 --speed-limit 1 --speed-time 30 -o "$tmp" \
    -w 'http=%{http_code} geladen=%{size_download}B tempo=%{speed_download}B/s dauer=%{time_total}s' "$url") || dl_rc=$?
  log "<<< Download Versuch $attempt: curl_rc=$dl_rc $dl_info (Datei jetzt $(wc -c < "$tmp") Bytes)"
  [[ $dl_rc -eq 0 ]] && break
  echo "  Download hängt/abgebrochen (curl $dl_rc) bei $(du -h "$tmp" | cut -f1) – Versuch $((attempt + 1)) in 3 s ..." >&2
  sleep 3
done
[[ $dl_rc -eq 0 ]] || die "Download nach 10 Versuchen fehlgeschlagen. Audio ist bezahlt, Datei manuell laden: $url"

# Wir nehmen, was zurückkommt: Format am Dateiinhalt erkennen, nicht an der Anfrage
magic=$(head -c 12 "$tmp" | od -An -tx1 | tr -d ' \n')
case "$magic" in
  52494646????????57415645*) got=wav ;;    # RIFF....WAVE
  494433*|fffb*|fff3*|fff2*) got=mp3 ;;    # ID3 / MPEG-Frame
  664c6143*)                 got=flac ;;   # fLaC
  4f676753*)                 got=ogg ;;    # OggS (opus)
  fff1*|fff9*)               got=aac ;;    # ADTS
  *)                         got="${api_format:-bin}" ;;
esac
log "Inhalt erkannt als: $got (Magic $magic, API sagt: ${api_format:-?})"

# Vollständigkeit: curl prüft Content-Length (sonst curl 18). Bei WAV zusätzlich die Größe im Header.
size=$(wc -c < "$tmp")
[[ $size -gt 44 ]] || die "Download zu klein ($size Bytes) – Datei manuell laden: $url"
if [[ "$got" == wav ]]; then
  riff=$(head -c 8 "$tmp" | tail -c 4 | od -An -tu4 | tr -d ' ')
  if [[ "$riff" != 4294967295 && $((riff + 8)) -ne $size ]]; then
    die "WAV unvollständig: Header sagt $((riff + 8)) Bytes, erhalten $size – Datei manuell laden: $url"
  fi
fi

output="${output%.*}.$got"
chmod 644 "$tmp"
mv "$tmp" "$output"
rm -f "$state_file"

# Große WAV (unkomprimiert, ~11,5 MB/min) in kleine MP3 umwandeln – Mono reicht für Sprache
if [[ "$got" == wav && "${MP3:-1}" != 0 ]]; then
  if command -v ffmpeg >/dev/null; then
    mp3="${output%.*}.mp3"
    echo "Wandle WAV ($(du -h "$output" | cut -f1)) in MP3 um ($MP3_BITRATE, Mono) ..." >&2
    if ffmpeg -hide_banner -loglevel error -stats -y -i "$output" -ac 1 -b:a "$MP3_BITRATE" "$mp3"; then
      log "Umgewandelt: $output ($(wc -c < "$output") B) -> $mp3 ($(wc -c < "$mp3") B)"
      [[ "$KEEP_WAV" == 1 ]] || rm -f "$output"
      output="$mp3"
    else
      rm -f "$mp3"
      echo "Umwandlung fehlgeschlagen – die WAV bleibt erhalten." >&2
      log "ffmpeg fehlgeschlagen, WAV bleibt"
    fi
  else
    echo "Hinweis: ffmpeg fehlt, daher bleibt es bei der großen WAV. Installieren: sudo apt install ffmpeg" >&2
  fi
fi
echo "Fertig: $output ($(du -h "$output" | cut -f1))" >&2
log "Fertig: $output ($(wc -c < "$output") Bytes)"
if [[ -n "$billed" && -n "$credits_per_10k" ]]; then
  echo "Abgerechnet: $billed Zeichen = $(cost "$billed")" >&2
  log "Abgerechnet: $billed Zeichen = $(cost "$billed")"
fi
