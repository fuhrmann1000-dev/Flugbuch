package de.windenshelter.flugbuch.configuration.helper;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.sql.DataSource;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * One-time move from the old helper model (ticket #54: competition HG/PG +
 * weekdays) to events with real dates (ticket #66).
 *
 * Hibernate's {@code ddl-auto: update} creates the new tables but never drops
 * the old NOT NULL column {@code helpers.competition}, which would make every
 * new insert fail. So, on startup, if that column still exists:
 * <ol>
 *   <li>each old sign-up is moved to the matching seeded event (HG / PG), each
 *       weekday becomes the date with that weekday inside the event; a sign-up
 *       without any weekday gets all days of the event,</li>
 *   <li>pending (unconfirmed) old tokens are discarded,</li>
 *   <li>the old column and tables are dropped.</li>
 * </ol>
 * Does nothing on a database that never had the old model.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(5)
public class LegacyHelperSchemaMigration implements CommandLineRunner {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final HelperEventRepository eventRepository;

    @Override
    public void run(String... args) throws SQLException {
        if (columnExists("helpers", "competition")) {
            migrateHelpers();
        }
        if (tableExists("helper_confirmation_token_days")) {
            jdbcTemplate.execute("DROP TABLE helper_confirmation_token_days");
        }
        if (columnExists("helper_confirmation_tokens", "competition")) {
            jdbcTemplate.update("DELETE FROM helper_confirmation_tokens WHERE competition IS NOT NULL");
            jdbcTemplate.execute("ALTER TABLE helper_confirmation_tokens DROP COLUMN competition");
            log.info("Legacy helper migration: dropped old pending confirmation tokens");
        }
    }

    private void migrateHelpers() throws SQLException {
        Map<String, HelperEvent> events = Map.of(
                "HG", eventRepository.findFirstByNameIgnoreCase(HelperEventSeeder.HG_EVENT).orElse(null),
                "PG", eventRepository.findFirstByNameIgnoreCase(HelperEventSeeder.PG_EVENT).orElse(null));

        Map<Long, Set<DayOfWeek>> daysByHelper = new HashMap<>();
        if (tableExists("helper_available_days")) {
            jdbcTemplate.query("SELECT helper_id, day_of_week FROM helper_available_days", rs -> {
                daysByHelper.computeIfAbsent(rs.getLong(1), k -> new LinkedHashSet<>())
                        .add(DayOfWeek.valueOf(rs.getString(2)));
            });
        }

        int moved = 0;
        for (Map<String, Object> row : jdbcTemplate.queryForList("SELECT id, competition FROM helpers")) {
            long helperId = ((Number) row.get("id")).longValue();
            HelperEvent event = events.get(String.valueOf(row.get("competition")));
            if (event == null) {
                log.warn("Legacy helper migration: helper {} has unknown competition {}, no days moved",
                        helperId, row.get("competition"));
                continue;
            }
            for (LocalDate date : datesFor(event, daysByHelper.getOrDefault(helperId, Set.of()))) {
                jdbcTemplate.update(
                        "INSERT INTO helper_availabilities (helper_id, event_id, available_date) VALUES (?, ?, ?)",
                        helperId, event.getId(), date);
            }
            moved++;
        }

        if (tableExists("helper_available_days")) {
            jdbcTemplate.execute("DROP TABLE helper_available_days");
        }
        jdbcTemplate.execute("ALTER TABLE helpers DROP COLUMN competition");
        log.info("Legacy helper migration: moved {} helpers to dated events", moved);
    }

    /** Dates inside the event matching the weekdays; no weekdays means every day of the event. */
    static List<LocalDate> datesFor(HelperEvent event, Set<DayOfWeek> weekdays) {
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate d = event.getFirstDay(); !d.isAfter(event.getLastDay()); d = d.plusDays(1)) {
            if (weekdays.isEmpty() || weekdays.contains(d.getDayOfWeek())) {
                dates.add(d);
            }
        }
        return dates;
    }

    private boolean columnExists(String table, String column) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            return exists(meta.getColumns(connection.getCatalog(), null, table, column))
                    || exists(meta.getColumns(connection.getCatalog(), null, table.toUpperCase(), column.toUpperCase()));
        }
    }

    private boolean tableExists(String table) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            return exists(meta.getTables(connection.getCatalog(), null, table, new String[] {"TABLE"}))
                    || exists(meta.getTables(connection.getCatalog(), null, table.toUpperCase(), new String[] {"TABLE"}));
        }
    }

    private static boolean exists(ResultSet resultSet) throws SQLException {
        try (resultSet) {
            return resultSet.next();
        }
    }
}
