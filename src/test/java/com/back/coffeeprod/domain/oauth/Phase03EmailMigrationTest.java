package com.back.coffeeprod.domain.oauth;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@Tag("oauth-infra")
class Phase03EmailMigrationTest {
    private static final String PASSWORD = "phase03-migration-synthetic";
    @Container
    static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:16-alpine")
            .withEnv("POSTGRES_PASSWORD", PASSWORD).withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*", 2));

    @Test void normalizesPersistedEmailWithoutChangingAccountAndEnforcesDatabaseUniqueness() throws SQLException {
        String schema = "upgrade_ok";
        migrate(schema, "21");
        try (var connection = connect(schema); var sql = connection.createStatement()) {
            addMember(connection, " Mixed@Example.test ", "original");
            migrate(schema, "24");
            try (var row = sql.executeQuery("select email,password,nickname,token_version,profile_image_key from member")) {
                assertTrue(row.next());
                assertEquals("mixed@example.test", row.getString("email"));
                assertEquals("existing-password-hash", row.getString("password"));
                assertEquals("original", row.getString("nickname"));
                assertEquals(0, row.getLong("token_version"));
                assertNull(row.getString("profile_image_key"));
            }
            assertEquals("23505", assertThrows(SQLException.class,
                    () -> addMember(connection, "MIXED@EXAMPLE.test", "duplicate")).getSQLState());
        }
    }

    @Test void normalizedCollisionRollsBackEntireMigration() throws SQLException {
        String schema = "upgrade_conflict";
        migrate(schema, "21");
        try (var connection = connect(schema); var sql = connection.createStatement()) {
            addMember(connection, " First@Example.test ", "first");
            addMember(connection, "first@example.test", "second");
            assertThrows(FlywayException.class, () -> migrate(schema, "24"));
            try (var row = sql.executeQuery("select email from member where nickname='first'")) {
                assertTrue(row.next());
                assertEquals(" First@Example.test ", row.getString(1));
            }
            try (var row = sql.executeQuery("select count(*) from flyway_schema_history where version in ('22','23','24') and success")) {
                assertTrue(row.next());
                assertEquals(0, row.getInt(1));
            }
        }
    }

    private void migrate(String schema, String target) {
        Flyway.configure().dataSource(url(), "postgres", PASSWORD).schemas(schema)
                .locations("classpath:db/migration").target(target).load().migrate();
    }

    private Connection connect(String schema) throws SQLException {
        return DriverManager.getConnection(url() + "?currentSchema=" + schema, "postgres", PASSWORD);
    }

    private String url() {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/postgres";
    }

    private void addMember(Connection connection, String email, String nickname) throws SQLException {
        try (var insert = connection.prepareStatement("""
                insert into member(email,password,name,nickname,role,grade,status)
                values (?, 'existing-password-hash', '기존 회원', ?, 'USER','BRONZE','ACTIVE')
                """)) {
            insert.setString(1, email);
            insert.setString(2, nickname);
            insert.executeUpdate();
        }
    }
}
