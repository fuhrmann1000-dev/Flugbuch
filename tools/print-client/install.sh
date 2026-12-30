#!/usr/bin/env bash
# Richtet den Abholdienst für den Tagesausdruck auf dem Rechner im
# Flugvorbereitungsraum ein (Ticket #68). Aufruf: sudo ./install.sh
set -euo pipefail
cd "$(dirname "$0")"

[ "$(id -u)" -eq 0 ] || { echo "Bitte mit sudo ausführen"; exit 1; }

apt-get install -y curl python3 cups-client >/dev/null

id flugbuch-print >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin flugbuch-print

install -m 755 flugbuch-print.sh /usr/local/bin/flugbuch-print
install -m 644 flugbuch-print.service flugbuch-print.timer /etc/systemd/system/
install -d -m 750 -o root -g flugbuch-print /etc/flugbuch-print

echo "Verfügbare Drucker:"
lpstat -p 2>/dev/null || echo "  (keine – erst den Drucker in CUPS einrichten)"
read -r -p "Druckername (leer = Standarddrucker): " PRINTER
read -r -p "Flugbuch-Adresse [https://flugbuch.windenshelter.de]: " URL
URL=${URL:-https://flugbuch.windenshelter.de}
printf 'FLUGBUCH_URL=%s\nPRINTER=%s\n' "$URL" "$PRINTER" > /etc/flugbuch-print/config
chmod 640 /etc/flugbuch-print/config; chgrp flugbuch-print /etc/flugbuch-print/config

read -r -s -p "Token aus dem Flugbuch (Verbindungen → Tagesausdruck → Neues Token): " TOKEN; echo
printf '%s\n' "$TOKEN" > /etc/flugbuch-print/token; unset TOKEN
chmod 640 /etc/flugbuch-print/token; chgrp flugbuch-print /etc/flugbuch-print/token

systemctl daemon-reload
systemctl enable --now flugbuch-print.timer
systemctl start flugbuch-print.service && echo "Erster Abruf erfolgreich." \
  || { echo "Erster Abruf fehlgeschlagen:"; journalctl -u flugbuch-print -n 20 --no-pager; }
