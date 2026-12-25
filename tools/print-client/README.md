# Druckrechner im Flugvorbereitungsraum (Ticket #68)

Der Rechner holt die Tagesausdrucke selbst beim Flugbuch ab. Er braucht nur
Internet und einen Drucker in CUPS. Ein VPN oder ein offener Port ist nicht nötig.

## Ablauf

1. Um 23:00 erzeugt das Flugbuch die PDFs des Tages, getrennt in **UL** und
   **Drachen/Gleitschirm**, nur an Tagen mit Flügen.
2. Dieser Rechner fragt alle 15 Minuten und 2 Minuten nach dem Hochfahren nach
   offenen Aufträgen, druckt sie mit `lp` und meldet „gedruckt“ zurück.
3. Ist bis 8:00 nichts abgeholt, geht eine Mail mit den PDFs an den Admin.
   War der Rechner aus, druckt er beim nächsten Start nach.

## Einrichten

1. Den Drucker in CUPS einrichten und eine Testseite drucken (`lpstat -p` zeigt den Namen).
2. Im Flugbuch als Admin: **Verbindungen → Druckrechner → Neues Token**. Das Token wird nur einmal angezeigt.
3. Diesen Ordner auf den Rechner kopieren und ausführen:
   ```bash
   sudo ./install.sh
   ```
   Das Skript fragt nach dem Druckernamen und dem Token.
4. Im Flugbuch **Tagesausdruck aktiv** anhaken. Zum Test für einen Tag mit
   Flügen **Für Datum drucken** wählen. Nach spätestens 15 Minuten kommt der
   Ausdruck, sofort geht es mit `sudo systemctl start flugbuch-print`.

## Prüfen

```bash
systemctl list-timers flugbuch-print.timer
journalctl -u flugbuch-print -n 30
```

„Zuletzt gesehen“ unter Verbindungen → Druckrechner zeigt, wann der Rechner zuletzt nachgefragt hat.

Token austauschen: Im Flugbuch ein neues erzeugen und auf dem Rechner in
`/etc/flugbuch-print/token` eintragen. Das alte Token ist damit sofort ungültig.
