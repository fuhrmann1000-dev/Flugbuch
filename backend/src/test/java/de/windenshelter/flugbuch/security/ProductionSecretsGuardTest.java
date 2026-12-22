package de.windenshelter.flugbuch.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ProductionSecretsGuardTest {

    private static final String STRONG_SECRET = "a3f9c1e7b2d84f6a9e0c5b7d1f3a8e2c";

    @Test
    void acceptsRealSecrets() {
        ProductionSecretsGuard guard = new ProductionSecretsGuard(STRONG_SECRET, "S3cure-Admin!", "db-Pa55word", "");

        assertThat(guard.findProblems()).isEmpty();
    }

    @Test
    void rejectsDevelopmentDefaults() {
        ProductionSecretsGuard guard = new ProductionSecretsGuard(
                "local-dev-only-secret-do-not-use-in-production-9f3a7c1e",
                "admin-local-dev-only-change-in-production",
                "flugbuch_password",
                "local-dev-only-settings-key");

        assertThat(guard.findProblems()).hasSize(4);
        assertThatThrownBy(guard::verify)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageContaining("ADMIN_PASSWORD")
                .hasMessageContaining("SPRING_DATASOURCE_PASSWORD")
                .hasMessageContaining("SETTINGS_ENCRYPTION_KEY");
    }

    @Test
    void rejectsShortJwtSecret() {
        ProductionSecretsGuard guard = new ProductionSecretsGuard("zu-kurz", "S3cure-Admin!", "db-Pa55word", "");

        assertThat(guard.findProblems()).singleElement().asString().contains("JWT_SECRET");
    }
}
