package com.rawanvil.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mysql.MySQLContainer;

class ApplicationIntegrationTest {
    @Test
    void startsWithMysql() throws SQLException {
        try (var db = new MySQLContainer("mysql:8.0.46")) {
            db.withTmpFs(java.util.Map.of("/var/lib/mysql", "rw"));
            db.start();
            verifyApplication(db);
        }
    }

    private void verifyApplication(MySQLContainer db) throws SQLException {
        try (var app = new SpringApplicationBuilder(Application.class)
                    .run("--server.port=0", "--spring.datasource.url=" + db.getJdbcUrl(),
                            "--spring.datasource.username=" + db.getUsername(),
                            "--spring.datasource.password=" + db.getPassword())) {
            verifySchema(db, app);
        }
    }

    static void verifySchema(MySQLContainer database, ConfigurableApplicationContext app) throws SQLException {
        var sql = """
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                GROUP BY table_name
                HAVING SUM(column_name IN ('created_at','updated_at')
                        AND column_type = 'datetime(6)' AND is_nullable = 'NO') <> 2
                    OR SUM(data_type IN ('datetime','timestamp','time') AND column_type <> 'datetime(6)') > 0
                    OR SUM(column_name REGEXP '(^|_)(amount|price|cost|fee|krw)$'
                        AND data_type NOT IN ('bigint','int','smallint','mediumint','tinyint')) > 0
                """;
        try (var db = database.createConnection(""); var stmt = db.createStatement();
                var rows = stmt.executeQuery(sql)) {
            assertTrue(!rows.next(), "Use required datetime(6) audit fields and integer KRW amounts.");
        }
        assertEquals("validate", app.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"));
    }
}
