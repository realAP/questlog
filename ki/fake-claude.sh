#!/bin/sh
if [ -n "$FAKE_LOGGED_OUT" ]; then printf '%s' '{"type":"result","is_error":true,"result":"Not logged in · Please run /login"}'; exit 0; fi
# Nur für Tests: tut so, als wäre es Claude Code.
[ -n "$FAKE_ARGS_FILE" ] && printf '%s\n' "$*" > "$FAKE_ARGS_FILE"
task=$(cat)
# Übersetzen: jeder Absatz bekommt „DE:“ davor.
case "$task" in
  *'<gespraech>'*)
    # Chat: die letzte Frage kommt umgedreht zurück, damit der Test sie wiedererkennt.
    body=$(printf '%s' "$task" | sed -n '/<gespraech>/,/<\/gespraech>/p' | grep '^Leser: ' | tail -1 | sed 's/^Leser: //')
    # Mit stream-json tut er so, als suchte er, und lässt sich dabei kurz Zeit – so kann ein Test
    # nachsehen, was /chat/live während des Laufs meldet.
    case "$*" in
      *stream-json*)
        printf '%s\n' '{"type":"assistant","message":{"content":[{"type":"tool_use","name":"WebSearch","input":{"query":"Kafka Grenzen"}}]}}'
        sleep "${FAKE_SEARCH_SECONDS:-1}";;
    esac
    node -e 'process.stdout.write(JSON.stringify({type:"result",is_error:false,result:"<antwort>\nDazu: "+process.argv[1]+"\n</antwort>"})+"\n")' "$body"
    exit 0;;
  *'Fasse den Artikel'*)
    # Zusammenfassen: der erste Satz des Artikels muss reichen.
    body=$(printf '%s' "$task" | sed -n '/<artikel>/,/<\/artikel>/p' | sed '1d;$d' | grep -v '^$' | head -1)
    node -e 'process.stdout.write(JSON.stringify({type:"result",is_error:false,result:"<zusammenfassung>\n"+process.argv[1]+"\n</zusammenfassung>"}))' "$body"
    exit 0;;
  *'<rohtext>'*)
    # Putzen: Zeilen mit „Werbung“ oder „Menü“ fliegen raus, der Rest bleibt.
    body=$(printf '%s' "$task" | sed -n '/<rohtext>/,/<\/rohtext>/p' | sed '1d;$d' | grep -v -e 'Werbung' -e 'Menü')
    node -e 'process.stdout.write(JSON.stringify({type:"result",is_error:false,result:"<artikel sprache=\"de\">\n"+process.argv[1]+"\n</artikel>"}))' "$body"
    exit 0;;
  *'<artikel>'*)
    body=$(printf '%s' "$task" | sed -n '/<artikel>/,/<\/artikel>/p' | sed '1d;$d' | sed 's/^\(..*\)$/DE: \1/')
    node -e 'process.stdout.write(JSON.stringify({type:"result",is_error:false,result:"Hier:\n<uebersetzung>\n"+process.argv[1]+"\n</uebersetzung>"}))' "$body"
    exit 0;;
esac
# Herausziehen: speichert eine Beispielseite und antwortet mit JSON.
cat > page.html <<'HTML'
<html><body><nav><a>Start</a></nav><h1>Titel</h1><p>Erster   Absatz.</p>
<div class="ad"><p>Werbung</p></div><p>Zweiter Absatz mit »Zitat«.</p><footer><p>Impressum</p></footer></body></html>
HTML
printf '%s' '{"type":"result","is_error":false,"result":"Fertig.\n{\"status\":\"ok\",\"file\":\"page.html\",\"blocks\":\"1-2,4\",\"language\":\"de\",\"title\":\"Titel\"}"}'
