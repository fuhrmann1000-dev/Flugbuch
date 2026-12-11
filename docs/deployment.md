# Deployment auf den Server

Prozessbeschreibung für die Einrichtung des Servers `212.132.106.231` und der automatischen Auslieferung über GitHub Actions (Tickets #59, #60).

## Überblick

```
Merge auf main
   └─► GitHub Action "Deploy to VPS"
         1. rsync: backend/, frontend/, Compose-Dateien  ──►  /opt/flugbuch auf dem Server
         2. ssh:   docker compose … up -d --build
         3. ssh:   warten, bis /actuator/health = UP, sonst Action rot + Backend-Log

Server (nur Port 80 offen)
   flugbuch-frontend (nginx) ── /api/ ──► flugbuch-backend ──► flugbuch-db
```

Auf dem Server liegen nur zwei Dinge dauerhaft, die der Workflow nie anfasst:

- `/opt/flugbuch/.env` mit allen Passwörtern
- das Docker-Volume `flugbuch_db_data` mit der Datenbank

## Einmalige Einrichtung

Alle Schritte als `root` auf dem Server, außer wo „lokal“ steht.

### 1. Bestandsaufnahme

```bash
hostnamectl                       # Betriebssystem
docker --version; docker compose version   # Compose muss >= 2.24 sein
ss -tlnp | grep -E ':(80|443) '   # Belegt schon ein Webserver (Plesk/Apache/nginx) Port 80/443?
ls -la /var/www/html/putput       # Kopie aus dem alten Workflow
```

**Entscheidung:** Ist Port 80 frei, bleibt `HTTP_PORT=80`. Ist er belegt (z. B. durch Plesk), `HTTP_PORT=8088` setzen und den vorhandenen Webserver als Reverse Proxy davorschalten (Ticket #61).

### 2. Docker installieren (nur falls nicht vorhanden oder Compose zu alt)

```bash
apt-get update && apt-get install -y ca-certificates curl
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo $VERSION_CODENAME) stable" \
  > /etc/apt/sources.list.d/docker.list
apt-get update && apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
```

### 3. Benutzer für das Deployment anlegen

```bash
adduser --disabled-password --gecos "" deploy
usermod -aG docker deploy
mkdir -p /opt/flugbuch && chown deploy:deploy /opt/flugbuch
```

Hinweis: Mitglieder der Gruppe `docker` haben faktisch Root-Rechte. Der Schlüssel aus Schritt 4 ist deshalb so zu schützen wie ein Root-Zugang.

### 4. SSH-Schlüssel für GitHub erzeugen (lokal)

```bash
ssh-keygen -t ed25519 -C "github-actions-flugbuch" -f ~/.ssh/flugbuch-deploy -N ""
ssh-copy-id -i ~/.ssh/flugbuch-deploy.pub deploy@212.132.106.231
ssh -i ~/.ssh/flugbuch-deploy deploy@212.132.106.231 'docker ps'   # muss ohne Passwort klappen
```

### 5. `.env` auf dem Server anlegen

Vorlage ist `.env.example` aus dem Repo. Zufallswerte mit `openssl rand -base64 36`.

```bash
sudo -u deploy nano /opt/flugbuch/.env
chmod 600 /opt/flugbuch/.env
```

Mindestens zu setzen: `PUBLIC_URL`, `MYSQL_ROOT_PASSWORD`, `MYSQL_PASSWORD`, `JWT_SECRET`, `ADMIN_PASSWORD`, `SMTP_HOST` (+ Zugangsdaten), `MAIL_FROM`.
Fehlt einer dieser Werte oder ist es noch ein Entwicklungs-Default, startet das Backend absichtlich nicht.

### 6. Firewall

```bash
ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw enable && ufw status
```

Achtung: Docker umgeht ufw für veröffentlichte Ports. Deshalb öffnet `docker-compose.prod.yml` nur den Frontend-Port; Datenbank und Backend haben gar keinen Port nach außen.

### 7. GitHub einrichten

Repository → Settings → Secrets and variables → Actions → **Secrets**:

| Secret | Wert |
|---|---|
| `SSH_HOST` | `212.132.106.231` |
| `SSH_USER` | `deploy` |
| `SSH_PRIVATE_KEY` | Inhalt von `~/.ssh/flugbuch-deploy` (privater Schlüssel) |
| `SSH_KNOWN_HOSTS` | Ausgabe von `ssh-keyscan -H 212.132.106.231` |

Vor dem Eintragen von `SSH_KNOWN_HOSTS` den Fingerabdruck vergleichen: `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` auf dem Server muss zu `ssh-keyscan 212.132.106.231 | ssh-keygen -lf -` lokal passen.

Optional unter **Variables**: `DEPLOY_PATH`, falls nicht `/opt/flugbuch`.

### 8. Erstes Deployment

1. Pull Request mit diesen Änderungen nach `main` mergen, oder unter Actions → „Deploy to VPS“ → „Run workflow“ starten.
2. Action-Log prüfen: Am Ende muss „Backend ist UP“ stehen.
3. Im Browser `http://212.132.106.231` öffnen, mit `admin@flugbuch.local` und dem `ADMIN_PASSWORD` anmelden.
4. Passwort-vergessen-Funktion einmal auslösen, um den Mailversand zu prüfen.

### 9. Aufräumen

Nach erfolgreichem ersten Deployment die Kopie des alten Workflows entfernen, aber vorher prüfen, ob ein Webserver sie ausgeliefert hat (dann waren auch die Dev-Passwörter öffentlich lesbar):

```bash
rm -rf /var/www/html/putput
```

## Betrieb

| Aufgabe | Befehl (in `/opt/flugbuch`, als `deploy`) |
|---|---|
| Status | `docker compose -f docker-compose.yml -f docker-compose.prod.yml ps` |
| Backend-Log | `… logs -f flugbuch-backend` |
| Neustart | `… restart flugbuch-backend` |
| phpMyAdmin | `… --profile tools up -d phpmyadmin`, dann lokal `ssh -L 8081:127.0.0.1:8081 deploy@212.132.106.231` und `http://localhost:8081` |
| DB-Sicherung | `… exec flugbuch-db sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" flugbuch' > backup-$(date +%F).sql` |

## Fehlersuche

| Symptom | Ursache / Lösung |
|---|---|
| Action bricht bei „Container bauen“ mit `.env fehlt` ab | Schritt 5 nicht erledigt oder falscher `DEPLOY_PATH` |
| `required variable … is missing a value` | Wert in `.env` leer, siehe `.env.example` |
| Backend startet nicht, Log: `Unsichere Konfiguration im prod-Profil` | Entwicklungs-Default in `.env`, Meldung nennt die Variable |
| `Bind for 0.0.0.0:80 failed: port is already allocated` | Anderer Webserver auf Port 80 → `HTTP_PORT` ändern (Schritt 1) |
| `unknown tag !reset` | Docker Compose zu alt → Schritt 2 |
| `Permission denied (publickey)` in der Action | Öffentlicher Schlüssel fehlt in `/home/deploy/.ssh/authorized_keys` oder falsches `SSH_USER` |
| Anmeldung klappt, aber jede Seite meldet 401 | `JWT_SECRET` wurde geändert → neu anmelden |
| `ADMIN_PASSWORD` geändert, Login geht trotzdem nicht | Wird nur bei leerer Datenbank übernommen; Passwort im Profil ändern |
