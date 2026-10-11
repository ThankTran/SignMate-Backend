package com.signmate;

import static org.assertj.core.api.Assertions.*;

import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class ProductionMigrationsTest {

    @Test
    void upgradeBackfillsBothHeartbeatsAndReportedParticipant() throws Exception {
        String url =
            "jdbc:h2:mem:upgrade-" +
            java.util.UUID.randomUUID() +
            ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure()
            .dataSource(url, "sa", "")
            .locations("classpath:db/migration")
            .target("14")
            .load()
            .migrate();
        var caller = java.util.UUID.randomUUID();
        var callee = java.util.UUID.randomUUID();
        var call = java.util.UUID.randomUUID();
        try (
            var connection = DriverManager.getConnection(url, "sa", "");
            var statement = connection.createStatement()
        ) {
            for (var id : java.util.List.of(caller, callee))
                statement.executeUpdate(
                    "insert into app_users(id,firebase_uid,name,bio,user_type,profile_privacy,friend_list_privacy,stats_privacy,xp,streak,best_streak,created_at,version) values ('" +
                        id +
                        "','" +
                        id +
                        "','Test','','hearing','public','friends','public',0,0,0,current_timestamp,0)"
                );
            statement.executeUpdate(
                "insert into call_sessions(id,caller_id,callee_id,status,topic,created_at,started_at,last_ping_at) values ('" +
                    call +
                    "','" +
                    caller +
                    "','" +
                    callee +
                    "','active','Test',current_timestamp,current_timestamp,current_timestamp)"
            );
            statement.executeUpdate(
                "insert into call_reports(id,call_id,user_id,reason,created_at) values ('" +
                    java.util.UUID.randomUUID() +
                    "','" +
                    call +
                    "','" +
                    caller +
                    "','Test',current_timestamp)"
            );
        }
        Flyway.configure()
            .dataSource(url, "sa", "")
            .locations("classpath:db/migration")
            .load()
            .migrate();
        try (
            var connection = DriverManager.getConnection(url, "sa", "");
            var statement = connection.createStatement()
        ) {
            try (
                var rows = statement.executeQuery(
                    "select caller_ping_at=last_ping_at,callee_ping_at=last_ping_at from call_sessions"
                )
            ) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getBoolean(1)).isTrue();
                assertThat(rows.getBoolean(2)).isTrue();
            }
            try (var rows = statement.executeQuery("select reported_user_id from call_reports")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getObject(1)).isEqualTo(callee);
            }
            try (
                var rows = statement.executeQuery(
                    "select count(*) from questions where video_url like '/videos/vsl/%'"
                )
            ) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isEqualTo(240);
            }
        }
    }

    @Test
    void productionMigrationsLoadApprovedCurriculum() throws Exception {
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
            assertThat(rows.getInt(1)).isEqualTo(10);
            try (
                var catalog = connection.createStatement();
                var lessons = catalog.executeQuery(
                    "select l.id, l.published, count(q.id), count(distinct q.correct_option) from lessons l left join questions q on q.lesson_id=l.id group by l.id,l.published order by l.id"
                )
            ) {
                int count = 0;
                while (lessons.next()) {
                    count++;
                    assertThat(lessons.getBoolean(2)).isTrue();
                    assertThat(lessons.getInt(3)).isEqualTo(8);
                    assertThat(lessons.getInt(4)).isEqualTo(4);
                }
                assertThat(count).isEqualTo(30);
            }
        }
    }
}
