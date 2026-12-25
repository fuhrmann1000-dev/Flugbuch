# Deployment: Staging und Produktion

Prozessbeschreibung für den Betrieb des Flugbuchs auf dem Server `212.132.106.231` (IONOS, Ubuntu 24.04). Auf demselben Server laufen zwei Instanzen nebeneinander; Apache nimmt alle Anfragen an, kümmert sich um HTTPS und leitet an die richtige Instanz weiter.

| | Staging | Produktion |
|---|---|---|
| Adresse | https://flugbuch-staging.windenshelter.de | https://flugbuch.windenshelter.de |
| Verzeichnis | `/opt/flugbuch/staging` | `/opt/flugbuch/production` |
| `COMPOSE_PROJECT_NAME` | `flugbuch-staging` | `flugbuch-production` |
| Lokaler Port (`HTTP_PORT`) | 8089 | 8088 |
| Mails | Mailpit (werden abgefangen, nicht zugestellt) | echter SMTP-Server |
| Ausgelöst durch | Merge auf `main` | Tag `v*` oder manuell |

```
Browser ──HTTPS──► Apache (Port 443, Zertifikat)
                     ├─ flugbuch.windenshelter.de         ──► 127.0.0.1:8088 ──► Instanz production
                     ├─ flugbuch-staging.windenshelter.de ──► 127.0.0.1:8089 ──► Instanz staging
                     └─ cloud.windenshelter.de            ──► Nextcloud

Instanz = flugbuch-frontend (nginx) ── /api/ ──► flugbuch-backend ──► flugbuch-db
```

Jede Instanz hat eigene Container, ein eigenes Docker-Netz und eine eigene Datenbank (Volume `<COMPOSE_PROJECT_NAME>_db_data`). Was auf Staging passiert, berührt die Produktion nicht.

## Ablauf einer Auslieferung

1. Pull Request nach `main` → CI prüft Tests, Frontend-Build und Docker-Images.
2. Merge → die Action „Deploy“ liefert an **Staging** aus und wartet, bis `/actuator/health` UP meldet; sonst wird sie rot und zeigt das Backend-Log.
3. Auf Staging testen.
4. Freigabe für die Produktion: ein Tag setzen, z. B. `git tag v1.0.0 && git push origin v1.0.0`, oder unter Actions → „Deploy“ → „Run workflow“ → `production`. Ist im Environment `production` ein Reviewer eingetragen, wartet die Action auf dessen Bestätigung.

## Einmalige Einrichtung

Alle Befehle als `steffen` auf dem Server, außer wo „lokal“ steht.

### 1. Docker installieren

```bash
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo $VERSION_CODENAME) stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
sudo apt update && sudo apt install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
docker compose version   # muss >= 2.24 sein
```

### 2. Benutzer und Verzeichnisse

```bash
sudo adduser --disabled-password --gecos "" deploy
sudo usermod -aG docker deploy
sudo mkdir -p /opt/flugbuch/production /opt/flugbuch/staging
sudo chown -R deploy:deploy /opt/flugbuch
```

Mitglieder der Gruppe `docker` haben faktisch Root-Rechte. Der Schlüssel aus Schritt 3 ist deshalb so zu schützen wie ein Root-Zugang.

### 3. SSH-Schlüssel für GitHub

Lokal erzeugen und den öffentlichen Teil auf den Server kopieren:

```bash
ssh-keygen -t ed25519 -C "github-actions-flugbuch" -f ~/.ssh/flugbuch-deploy -N ""
scp ~/.ssh/flugbuch-deploy.pub steffen@212.132.106.231:/tmp/
```

Auf dem Server eintragen (Passwort-Login ist abgeschaltet, `ssh-copy-id` geht deshalb nicht):

```bash
sudo install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
sudo sh -c 'cat /tmp/flugbuch-deploy.pub >> /home/deploy/.ssh/authorized_keys'
sudo chown deploy:deploy /home/deploy/.ssh/authorized_keys && sudo chmod 600 /home/deploy/.ssh/authorized_keys
rm /tmp/flugbuch-deploy.pub
```

Lokal testen: `ssh -i ~/.ssh/flugbuch-deploy deploy@212.132.106.231 'docker ps'` muss ohne Passwort durchlaufen.

### 4. `.env` je Instanz

Vorlage ist `.env.example` aus dem Repository. Für jede Instanz eine eigene Datei anlegen:

```bash
sudo -u deploy nano /opt/flugbuch/staging/.env
sudo -u deploy nano /opt/flugbuch/production/.env
sudo chmod 600 /opt/flugbuch/*/.env
```

| Variable | Staging | Produktion |
|---|---|---|
| `COMPOSE_PROJECT_NAME` | `flugbuch-staging` | `flugbuch-production` |
| `PUBLIC_URL` | `https://flugbuch-staging.windenshelter.de` | `https://flugbuch.windenshelter.de` |
| `HTTP_PORT` | `8089` | `8088` |
| `COMPOSE_PROFILES` | `mail` | leer |
| `PMA_LOCAL_PORT` / `MAILPIT_LOCAL_PORT` | `8082` / `8026` | `8081` / `8025` |
| `SMTP_*` | `mailpit`, `1025`, ohne Auth und TLS | echter SMTP-Server |
| Passwörter, `JWT_SECRET` | eigene Zufallswerte | eigene Zufallswerte, **nie** dieselben wie Staging |

Zufallswerte: `openssl rand -base64 36 | tr -d '/+='`. Fehlt ein Pflichtwert oder ist es ein Entwicklungs-Default, startet das Backend absichtlich nicht.

### 5. DNS bei Strato

Zwei **neue** A-Records anlegen, beide auf `212.132.106.231`, TTL 300:

- `flugbuch`
- `flugbuch-staging`

Nur diese beiden Subdomains anlegen bzw. ändern, nie die Hauptdomain `windenshelter.de`: auf der laufen Website und Mail des alten Servers. Prüfen:

```bash
dig +short flugbuch.windenshelter.de @ns3.stratoserver.net
dig +short flugbuch-staging.windenshelter.de @ns3.stratoserver.net
```

### 6. Apache als Reverse Proxy

```bash
sudo a2enmod proxy proxy_http headers
for inst in production:flugbuch:8088 staging:flugbuch-staging:8089; do
  IFS=: read name host port <<<"$inst"
  sudo tee /etc/apache2/sites-available/flugbuch-$name.conf >/dev/null <<EOF
<VirtualHost *:80>
    ServerName $host.windenshelter.de
    ProxyPreserveHost On
    ProxyPass / http://127.0.0.1:$port/
    ProxyPassReverse / http://127.0.0.1:$port/
    RequestHeader set X-Forwarded-Proto expr=%{REQUEST_SCHEME}
    Header always set X-Robots-Tag "noindex, nofollow"
</VirtualHost>
EOF
  sudo a2ensite flugbuch-$name
done
sudo apache2ctl configtest && sudo systemctl reload apache2
sudo certbot --apache -d flugbuch.windenshelter.de -d flugbuch-staging.windenshelter.de --redirect
```

`X-Robots-Tag` hält Suchmaschinen fern; bei der Produktion kann die Zeile entfallen, sobald das Flugbuch gefunden werden soll. Eine Passwortsperre (Basic Auth) vor Staging geht nicht: Das Flugbuch schickt sein Anmelde-Token im selben `Authorization`-Header.

Bis zum ersten Deployment zeigen beide Adressen „Service Unavailable“ (503).

### 7. GitHub einrichten

Repository → Settings → Secrets and variables → Actions → **Secrets** (gelten für beide Ziele):

| Secret | Wert |
|---|---|
| `SSH_HOST` | `212.132.106.231` |
| `SSH_USER` | `deploy` |
| `SSH_PRIVATE_KEY` | Inhalt von `~/.ssh/flugbuch-deploy` (privater Schlüssel) |
| `SSH_KNOWN_HOSTS` | Ausgabe von `ssh-keyscan -H 212.132.106.231` |

Vor dem Eintragen von `SSH_KNOWN_HOSTS` den Fingerabdruck vergleichen: `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` auf dem Server muss zu `ssh-keyscan 212.132.106.231 | ssh-keygen -lf -` lokal passen.

Repository → Settings → **Environments**: `staging` und `production` anlegen, jeweils mit der Variable `PUBLIC_URL` (Adresse aus der Tabelle oben). Bei `production` unter „Required reviewers“ dich selbst eintragen: Dann geht nichts ohne deine Bestätigung live.

### 8. Erstes Deployment

1. Den Pull Request mit dieser Konfiguration nach `main` mergen → Staging wird ausgeliefert.
2. Action-Log prüfen: Am Ende muss „Backend ist UP“ stehen.
3. `https://flugbuch-staging.windenshelter.de` öffnen, mit `admin@flugbuch.local` und dem `ADMIN_PASSWORD` aus der Staging-`.env` anmelden.
4. Passwort-vergessen auslösen und die Mail in Mailpit prüfen (siehe Betrieb).
5. Erst danach Produktion: Actions → „Deploy“ → „Run workflow“ → `production`.

## Betrieb

Alle Befehle im Verzeichnis der Instanz als `deploy`: `sudo -iu deploy`, dann `cd /opt/flugbuch/staging` bzw. `/opt/flugbuch/production`. Abkürzung: `C="docker compose -f docker-compose.yml -f docker-compose.prod.yml"`

| Aufgabe | Befehl |
|---|---|
| Status | `$C ps` |
| Backend-Log | `$C logs -f flugbuch-backend` |
| Neustart | `$C restart flugbuch-backend` |
| Mailpit (Staging) | lokal `ssh -L 8026:127.0.0.1:8026 steffen@212.132.106.231`, dann `http://localhost:8026` |
| phpMyAdmin | `$C --profile tools up -d phpmyadmin`, lokal `ssh -L 8082:127.0.0.1:8082 …` (Staging) bzw. `8081` (Produktion) |
| DB-Sicherung | `$C exec flugbuch-db sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" flugbuch' > backup-$(date +%F).sql` |

## Fehlersuche

| Symptom | Ursache / Lösung |
|---|---|
| Action bricht mit `.env fehlt` ab | Schritt 4 für dieses Ziel nicht erledigt |
| `COMPOSE_PROJECT_NAME … muss flugbuch-<ziel> sein` | Falscher Projektname in der `.env`; sonst würden sich beide Instanzen gegenseitig überschreiben |
| `required variable … is missing a value` | Wert in `.env` leer, siehe `.env.example` |
| Backend startet nicht, Log: `Unsichere Konfiguration im prod-Profil` | Entwicklungs-Default in `.env`, Meldung nennt die Variable |
| Browser zeigt 503 | Instanz läuft nicht oder falscher `HTTP_PORT`; `$C ps` prüfen |
| `unknown tag !reset` | Docker Compose zu alt → Schritt 1 |
| `Permission denied (publickey)` in der Action | Öffentlicher Schlüssel fehlt in `/home/deploy/.ssh/authorized_keys` oder falsches `SSH_USER` |
| Login wird nach wenigen Versuchen für alle gesperrt | Apache gibt die Client-IP nicht weiter; `ProxyPass` muss auf `127.0.0.1` zeigen, damit nginx Apache als vertrauenswürdig erkennt |
| `ADMIN_PASSWORD` geändert, Login geht trotzdem nicht | Wird nur bei leerer Datenbank übernommen; Passwort im Profil ändern |

## Schleppkladde-Import per FTPS (nur Produktion, Ticket #69)

Ablauf jeden Abend:

1. **21:00** – Cottbus legt die Tagesberichte als CSV-Dateien in das FTP-Verzeichnis. An Tagen ohne Flugbetrieb ist das Verzeichnis leer.
2. **22:00** – Das Flugbuch meldet sich per FTPS an (explizites TLS, Zertifikat und Hostname werden geprüft), listet das Verzeichnis und lädt jede `.csv`-Datei, die neu ist oder sich geändert hat.
3. Jede Datei wird ohne Doppelungen eingelesen und erst danach in `backend/import-daten/processed-files.txt` vermerkt (Name + SHA-256). Die Kopien bleiben in `backend/import-daten/`.
4. **22:30 und 23:30** – Nur wenn der Lauf fehlgeschlagen ist, wird er wiederholt. Schlägt auch der dritte Versuch fehl, geht eine Mail an `FTP_FAILURE_MAIL_TO`.
5. Von Hand: `POST /api/v1/imports/ftp` (nur Admin), z. B. nach einer Störung in Cottbus.

### Einrichten in `/opt/flugbuch/production/.env`

```bash
cd /opt/flugbuch/production
read -rs -p "FTP-Passwort: " P; echo
cat >> .env <<EOT
FTP_ENABLED=true
FTP_HOST=<hostname des Hosters, z. B. ddNNNNN.kasserver.com>
FTP_USERNAME=<benutzer>
FTP_PASSWORD=$P
FTP_REMOTE_DIRECTORY=/
FTP_FAILURE_MAIL_TO=<admin-adresse>
EOT
unset P
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d flugbuch-backend
```

- `FTP_HOST` muss der Name aus dem Zertifikat des Hosters sein, nicht die Domain. Prüfen mit: `openssl s_client -starttls ftp -connect <domain>:21 </dev/null 2>/dev/null | openssl x509 -noout -ext subjectAltName`
- In der **Staging-`.env`** bleibt `FTP_ENABLED` leer bzw. `false`.
- Erster Test: als Admin `POST /api/v1/imports/ftp` aufrufen und im Log `docker compose logs flugbuch-backend | grep "FTP import"` prüfen.

## Helfer-Veranstaltungen und Rolle Organisator (Ticket #66)

Ablauf:

1. **Beim ersten Start** legt das Backend „Flatlands HG 2027“ (26.–30.07.2027) und „GS Flatlands Altes Lager 2027“ (02.–06.08.2027) mit Status *Offen* an, aber nur, wenn noch keine Veranstaltung existiert.
2. **Alte Anmeldungen** (Wettbewerb HG/PG + Wochentage) werden einmalig auf diese Veranstaltungen übertragen: Jeder Wochentag wird zum passenden Datum, eine Anmeldung ohne Wochentage bekommt alle Tage. Unbestätigte alte Anmeldungen verfallen, die Betroffenen müssen das Formular neu absenden. Danach werden die alte Spalte und die alten Tabellen gelöscht. Vorher ein DB-Backup machen (siehe „Betrieb“).
3. **Organisator einrichten:** Die Person registriert sich zuerst normal im Flugbuch. Dann vergibt ein Admin die Rolle (eine Oberfläche dafür gibt es noch nicht):
   ```bash
   C="docker compose -f docker-compose.yml -f docker-compose.prod.yml"
   $C exec flugbuch-db sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" flugbuch -e "
     INSERT INTO pilot_roles (pilot_id, role_id)
     SELECT p.id, r.id FROM pilots p JOIN roles r ON r.name = '\''ORGANIZER'\''
     WHERE p.email = '\''<mail-adresse>'\''"'
   ```
   Die Rolle gilt ab der nächsten Anmeldung (neues Token).
4. **Organisator in der App:** Helfer → „Veranstaltungen verwalten“: anlegen, Tage und Anmeldeschluss ändern, schließen, archivieren. In der Helferliste je Veranstaltung die Übersicht pro Tag und der CSV-Export.
5. **Löschfrist:** Jede Nacht um 03:15 werden die Anmeldungen archivierter Veranstaltungen gelöscht, deren letzter Tag mehr als 6 Monate zurückliegt (`HELPER_RETENTION_MONTHS`). Dazu Helfer ohne Anmeldung und abgelaufene Bestätigungslinks.

## Verbindungen: FTP und Mail in der App pflegen (Ticket #74)

Ablauf:

1. **Einmalig auf dem Server** einen Schlüssel für die Passwörter erzeugen und in die `.env` der Produktion eintragen. Danach **nie mehr ändern**, sonst sind die gespeicherten Passwörter unlesbar:
   ```bash
   cd /opt/flugbuch/production
   echo "SETTINGS_ENCRYPTION_KEY=$(openssl rand -base64 32)" | sudo tee -a .env >/dev/null
   ```
   Den Schlüssel zusätzlich sicher aufbewahren (z. B. Passwortmanager). Danach neu deployen oder `up -d flugbuch-backend`.
2. **In der App** als Admin: Navigation → **Verbindungen**.
   - FTP: Server (bei All-Inkl `ddNNNNN.kasserver.com`), Benutzer, Passwort, „Täglicher Abruf aktiv“ → Speichern → **FTP testen**.
   - Mail: Server, Verschlüsselung, Benutzer, Passwort, Absender → Speichern → **Testmail senden**.
3. Werte aus der App gehen vor die `.env`. „Auf Server-Konfiguration zurücksetzen“ löscht sie wieder. Beim ersten Speichern ohne Passworteingabe wird das Passwort aus der `.env` übernommen und verschlüsselt.
4. Ohne `SETTINGS_ENCRYPTION_KEY` startet die App normal, verweigert aber das Speichern von Passwörtern. Die Seite zeigt dann einen Hinweis.

## Images aus der GitHub Container Registry (Ticket #76)

Seit dem Speicher-Absturz am 22.12.2026 baut der Server nichts mehr selbst:

1. Der Workflow **Deploy** baut im Job `images` die Images `ghcr.io/fuhrmann1000-dev/flugbuch-backend` und `…-frontend` (Tags: Commit-SHA und `main`).
2. Der Job `deploy` überträgt nur die Compose-Dateien, meldet den Server für diesen Lauf bei der Registry an und startet mit `pull` + `up -d --no-build`.
3. **Zurückrollen** auf einen früheren Stand (SHA aus der GitHub-Commit-Liste):
   ```bash
   cd /opt/flugbuch/production
   echo "<GitHub-Token mit read:packages>" | sudo docker login ghcr.io -u <github-user> --password-stdin
   sudo FLUGBUCH_IMAGE_TAG=<sha> docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d
   sudo docker logout ghcr.io
   ```
4. Speichergrenzen in `docker-compose.prod.yml`: Datenbank 384 MB, Backend 640 MB, Frontend und Mailpit je 64 MB.
5. Einmalig auf dem Server: 4 GB Swap (`/swapfile`, `vm.swappiness=10`) und `docker builder prune -f`.

## Tagesausdruck im Flugvorbereitungsraum (Ticket #68)

Der Druckrechner am Platz holt die Ausdrucke selbst per HTTPS ab, ein VPN ist nicht nötig:

1. **23:00 (Berlin):** Das Backend erzeugt die PDFs des Tages, `flugbuch-<Datum>-ul.pdf` und `…-hg-gs.pdf`, nur für Gruppen mit Flügen. Sie liegen in `backend/print-daten/` und werden als Druckaufträge gespeichert. Als UL gilt jeder Eintrag mit Kennzeichen.
2. **Alle 15 Minuten und beim Hochfahren:** Der Rechner fragt `GET /api/v1/print-client/jobs` ab, mit seinem Token im Header `X-Print-Token`. Er lädt die PDFs, druckt sie mit `lp` und meldet `POST …/jobs/{id}/printed`.
3. **08:00:** Ist bis dahin nichts abgeholt, geht eine Mail mit den PDFs an die eingetragene Adresse.
4. **Einstellungen** (nur Admin, Verbindungen → Tagesausdruck): einschalten, Fehler-Mail, **Neues Token**, „Für Datum drucken“ zum Nachdrucken, Liste der letzten Aufträge.
5. **Einrichten des Druckrechners:** siehe `tools/print-client/README.md` (`sudo ./install.sh`).

Auf Staging den Tagesausdruck nicht einschalten. Die Einstellung liegt in der jeweiligen Datenbank, Staging ist also unabhängig von der Produktion.
