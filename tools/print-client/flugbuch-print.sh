#!/usr/bin/env bash
# Holt offene Druckaufträge vom Flugbuch ab und druckt sie (Ticket #68).
#
# Läuft auf dem Rechner im Flugvorbereitungsraum, per systemd-Timer alle
# 15 Minuten und kurz nach dem Hochfahren. Ablauf:
#   1. offene Aufträge abfragen (HTTPS, Token im Header X-Print-Token)
#   2. jedes PDF herunterladen und mit lp an den Drucker geben
#   3. dem Flugbuch "gedruckt" melden
# Ein Auftrag, der nicht gedruckt werden konnte, bleibt offen und wird beim
# nächsten Lauf erneut versucht.
set -euo pipefail

CONFIG=/etc/flugbuch-print/config
TOKEN_FILE=/etc/flugbuch-print/token

# shellcheck source=/dev/null
. "$CONFIG"                       # setzt FLUGBUCH_URL und optional PRINTER
: "${FLUGBUCH_URL:?FLUGBUCH_URL fehlt in $CONFIG}"
API="${FLUGBUCH_URL%/}/api/v1/print-client"

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
umask 077

# Token als Header-Datei, damit es nicht in der Prozessliste (ps) auftaucht.
printf 'X-Print-Token: %s\n' "$(tr -d '[:space:]' < "$TOKEN_FILE")" > "$TMP/header"

curl -fsS --max-time 30 -H @"$TMP/header" "$API/jobs" -o "$TMP/jobs.json"

python3 - "$TMP/jobs.json" > "$TMP/jobs.txt" <<'PY'
import json, sys
for job in json.load(open(sys.argv[1])):
    print(job["id"], job["title"].replace(" ", "_"), job["flightDate"])
PY

if [ ! -s "$TMP/jobs.txt" ]; then
    exit 0
fi

while read -r id title date; do
    pdf="$TMP/$id.pdf"
    if ! curl -fsS --max-time 60 -H @"$TMP/header" "$API/jobs/$id/pdf" -o "$pdf"; then
        echo "Auftrag $id: Download fehlgeschlagen" >&2
        continue
    fi
    if [ "$(head -c 4 "$pdf")" != "%PDF" ]; then
        echo "Auftrag $id: Antwort ist kein PDF" >&2
        continue
    fi
    if ! lp ${PRINTER:+-d "$PRINTER"} -t "${title} ${date}" -o fit-to-page "$pdf" >/dev/null; then
        echo "Auftrag $id: lp fehlgeschlagen" >&2
        continue
    fi
    curl -fsS --max-time 30 -X POST -H @"$TMP/header" "$API/jobs/$id/printed"
    echo "Auftrag $id (${title//_/ } $date) an den Drucker gegeben"
done < "$TMP/jobs.txt"
