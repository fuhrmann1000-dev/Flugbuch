package de.windenshelter.flugbuch.configuration.print;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.Locale;

import javax.sql.DataSource;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * One-time change of {@code print_jobs.category} from a MySQL ENUM to
 * VARCHAR (ticket #85).
 *
 * Hibernate created the column as {@code enum('UL','HG_GS')}. The new group
 * ALL does not fit into it, and {@code ddl-auto: update} never changes an
 * existing column. So, on startup, if the column is still an ENUM, it becomes
 * {@code varchar(20)}; the stored values stay as they are. Does nothing on a
 * database where the column is already text (new databases, H2 in tests).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(6)
public class PrintJobCategoryColumnMigration implements CommandLineRunner {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) throws SQLException {
        if (categoryIsEnum()) {
            jdbcTemplate.execute("ALTER TABLE print_jobs MODIFY category VARCHAR(20) NOT NULL");
            log.info("print_jobs.category changed from ENUM to VARCHAR(20)");
        }
    }

    private boolean categoryIsEnum() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData meta = connection.getMetaData();
            String product = meta.getDatabaseProductName().toLowerCase(Locale.ROOT);
            if (!product.contains("mysql") && !product.contains("mariadb")) {
                return false;
            }
        }
        java.util.List<String> types = jdbcTemplate.queryForList(
                "SELECT DATA_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()"
                        + " AND TABLE_NAME = 'print_jobs' AND COLUMN_NAME = 'category'", String.class);
        return types.stream().anyMatch("enum"::equalsIgnoreCase);
    }
}
