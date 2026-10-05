package com.signmate;

import static org.assertj.core.api.Assertions.*;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class ProductionMigrationsTest {

    @Test
    void productionMigrationsDoNotLoadSampleCurriculum() throws Exception {
        String url =
            "jdbc:h2:mem:production-migrations;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";

        Flyway.configure()
            .dataSource(url, "sa", "")
            .locations("classpath:db/migration")
            .load()
            .migrate();

        try (
            var connection = DriverManager.getConnection(url, "sa", "");
            var statement = connection.createStatement();
            var rows = statement.executeQuery("select count(*) from chapters")
        ) {
            rows.next();
            assertThat(rows.getInt(1)).isZero();
        }
    }
}
