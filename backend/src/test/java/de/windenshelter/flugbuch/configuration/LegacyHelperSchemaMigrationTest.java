package de.windenshelter.flugbuch.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import de.windenshelter.flugbuch.configuration.helper.LegacyHelperSchemaMigration;
import de.windenshelter.flugbuch.repository.HelperEventRepository;

/**
 * Rebuilds the old ticket-#54 columns on H2, runs the migration and checks
 * that weekdays became dates of the seeded 2027 events (ticket #66).
 */
@SpringBootTest
@DirtiesContext
class LegacyHelperSchemaMigrationTest {

    @Autowired
    private LegacyHelperSchemaMigration migration;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HelperEventRepository eventRepository;

    @Test
    void movesWeekdaysToDates_andDropsOldColumns() throws Exception {
        jdbc.execute("ALTER TABLE helpers ADD COLUMN competition VARCHAR(10)");
        jdbc.execute("CREATE TABLE helper_available_days (helper_id BIGINT, day_of_week VARCHAR(20))");
        jdbc.execute("ALTER TABLE helper_confirmation_tokens ADD COLUMN competition VARCHAR(10)");
        jdbc.execute("CREATE TABLE helper_confirmation_token_days (token_id BIGINT, day_of_week VARCHAR(20))");
        jdbc.update("INSERT INTO helpers (first_name, last_name, phone, email, competition) VALUES ('A','B','1','a@x.de','HG')");
        jdbc.update("INSERT INTO helpers (first_name, last_name, phone, email, competition) VALUES ('C','D','2','c@x.de','PG')");
        jdbc.update("INSERT INTO helpers (first_name, last_name, phone, email, competition) VALUES ('E','F','3','e@x.de','XX')");
        Long hgHelper = jdbc.queryForObject("SELECT id FROM helpers WHERE email='a@x.de'", Long.class);
        jdbc.update("INSERT INTO helper_available_days VALUES (?, 'TUESDAY')", hgHelper);
        jdbc.update("INSERT INTO helper_available_days VALUES (?, 'SATURDAY')", hgHelper);
        jdbc.update("INSERT INTO helper_confirmation_tokens (token, expires_at, used, first_name, last_name, phone, email, competition)"
                + " VALUES ('old', CURRENT_TIMESTAMP, FALSE, 'A','B','1','a@x.de','HG')");

        migration.run();

        long hgEvent = eventRepository.findFirstByNameIgnoreCase("Flatlands HG 2027").orElseThrow().getId();
        long pgEvent = eventRepository.findFirstByNameIgnoreCase("GS Flatlands Altes Lager 2027").orElseThrow().getId();
        List<LocalDate> hgDates = jdbc.queryForList(
                "SELECT available_date FROM helper_availabilities WHERE helper_id = ? AND event_id = ?",
                LocalDate.class, hgHelper, hgEvent);
        assertThat(hgDates).containsExactly(LocalDate.of(2027, 7, 27));
        Integer pgDays = jdbc.queryForObject(
                "SELECT COUNT(*) FROM helper_availabilities a JOIN helpers h ON h.id = a.helper_id"
                        + " WHERE h.email = 'c@x.de' AND a.event_id = ?", Integer.class, pgEvent);
        assertThat(pgDays).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM helper_confirmation_tokens WHERE token = 'old'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS"
                + " WHERE UPPER(TABLE_NAME) = 'HELPERS' AND UPPER(COLUMN_NAME) = 'COMPETITION'", Integer.class)).isZero();

        // Second run on the migrated schema is a no-op.
        migration.run();

        jdbc.update("DELETE FROM helper_availabilities");
        jdbc.update("DELETE FROM helpers");
    }
}
