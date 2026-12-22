package de.windenshelter.flugbuch.security;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Refuses to start the server ("prod" profile) while a local development
 * default is still in place: the JWT secret, the admin password or the
 * database password from docker-compose.yml. Those defaults are in the public
 * repository, so running with them would mean anyone could sign tokens or log
 * in as admin. Fails loudly at startup instead of running insecurely.
 */
@Component
@Profile("prod")
public class ProductionSecretsGuard {

    static final int MIN_JWT_SECRET_LENGTH = 32;

    private final String jwtSecret;
    private final String adminPassword;
    private final String datasourcePassword;
    private final String settingsKey;

    public ProductionSecretsGuard(
            @Value("${jwt.secret}") String jwtSecret,
            @Value("${admin.password}") String adminPassword,
            @Value("${spring.datasource.password}") String datasourcePassword,
            @Value("${settings.encryption-key:}") String settingsKey) {
        this.jwtSecret = jwtSecret;
        this.adminPassword = adminPassword;
        this.datasourcePassword = datasourcePassword;
        this.settingsKey = settingsKey;
    }

    @EventListener(ApplicationStartedEvent.class)
    public void verify() {
        List<String> problems = findProblems();
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Unsichere Konfiguration im prod-Profil: " + String.join("; ", problems));
        }
    }

    List<String> findProblems() {
        List<String> problems = new ArrayList<>();
        if (jwtSecret == null || jwtSecret.contains("local-dev-only") || jwtSecret.length() < MIN_JWT_SECRET_LENGTH) {
            problems.add("JWT_SECRET fehlt, ist zu kurz (< " + MIN_JWT_SECRET_LENGTH + " Zeichen) oder ist der Entwicklungs-Default");
        }
        if (adminPassword == null || adminPassword.contains("local-dev-only")) {
            problems.add("ADMIN_PASSWORD fehlt oder ist der Entwicklungs-Default");
        }
        if (datasourcePassword == null || datasourcePassword.isBlank()
                || datasourcePassword.equals("flugbuch_password") || datasourcePassword.equals("password")) {
            problems.add("SPRING_DATASOURCE_PASSWORD fehlt oder ist der Entwicklungs-Default");
        }
        // An empty key is allowed (passwords then cannot be saved in the app), the dev default is not.
        if (settingsKey != null && settingsKey.contains("local-dev-only")) {
            problems.add("SETTINGS_ENCRYPTION_KEY ist der Entwicklungs-Default");
        }
        return problems;
    }
}
