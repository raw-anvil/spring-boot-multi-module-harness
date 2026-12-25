package com.rawanvil.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.json.JsonMapper;

class PartnerApiIntegrationTest {
    @Test
    void registrationsKeepIndependentValues() throws Exception {
        var first = register("First");
        var second = register("Second");
        org.junit.jupiter.api.Assertions.assertNotEquals(first, second);
        var before = storedNames();
        assertEquals("First", before.get(first));
        assertEquals("Second", before.get(second));
        assertEquals(400, post(url, "{\"name\":null}").statusCode());
        assertEquals(before, storedNames());
        var lookup = get(first.toString());
        assertEquals(200, lookup.statusCode());
        var json = JsonMapper.builder().build().readTree(lookup.body());
        assertEquals(first.toString(), json.get("id").asString());
        assertEquals("First", json.get("name").asString());
    }

    private UUID register(String name) throws IOException, InterruptedException {
        var mapper = JsonMapper.builder().build();
        var response = post(url, mapper.writeValueAsString(java.util.Map.of("name", name)));
        assertEquals(201, response.statusCode());
        return UUID.fromString(mapper.readTree(response.body()).get("id").asString());
    }

    private java.util.Map<UUID, String> storedNames() throws SQLException {
        var values = new java.util.HashMap<UUID, String>();
        try (var db = DB.createConnection(""); var statement = db.createStatement();
                var rows = statement.executeQuery("SELECT BIN_TO_UUID(id), name FROM partner")) {
            while (rows.next()) {
                values.put(UUID.fromString(rows.getString(1)), rows.getString(2));
            }
        }
        return values;
    }

    private static final MySQLContainer DB = new MySQLContainer("mysql:8.0.46");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static ConfigurableApplicationContext app;
    private static String url;

    @BeforeAll
    static void start() {
        DB.withTmpFs(java.util.Map.of("/var/lib/mysql", "rw"));
        DB.start();
        app = launch("local");
        statistics().setStatisticsEnabled(true);
        url = address(app);
    }

    private static ConfigurableApplicationContext launch(String profile) {
        return new SpringApplicationBuilder(Application.class).profiles(profile)
                .run("--server.port=0", "--spring.datasource.url=" + DB.getJdbcUrl(),
                        "--spring.datasource.username=" + DB.getUsername(),
                        "--spring.datasource.password=" + DB.getPassword());
    }

    private static String address(ConfigurableApplicationContext context) {
        var server = (WebServerApplicationContext) context;
        return "http://127.0.0.1:" + server.getWebServer().getPort() + "/partners";
    }

    @AfterAll
    static void stop() {
        java.util.Optional.ofNullable(app).ifPresent(ConfigurableApplicationContext::close);
        DB.stop();
    }

    @Test
    void exampleIsUnavailableOutsideLocal() throws IOException, InterruptedException {
        try (var other = launch("default")) {
            var mappings = other.getBean(org.springframework.web.servlet.mvc.method.annotation
                    .RequestMappingHandlerMapping.class);
            var base = Application.class.getPackageName() + ".";
            assertTrue(mappings.getHandlerMethods().values().stream()
                    .noneMatch(handler -> handler.getBeanType().getName().startsWith(base)),
                    "Do not expose local routes outside local");
            assertEquals(404, post(address(other), "{\"name\":\"blocked\"}").statusCode());
        }
    }

    @Test
    void roundTrip() throws IOException, InterruptedException, SQLException {
        statistics().clear();
        var response = post(url, "{\"name\":\"Partner A\"}");
        assertEquals(201, response.statusCode(), response.body());
        assertEquals(1, statistics().getPrepareStatementCount(), "POST /partners SQL budget");
        var json = JsonMapper.builder().build();
        var created = json.readTree(response.body());
        var id = UUID.fromString(created.get("id").asString());
        statistics().clear();
        var found = get(id.toString());
        assertEquals(200, found.statusCode());
        assertEquals(created, json.readTree(found.body()));
        assertEquals(1, statistics().getPrepareStatementCount(), "GET /partners/{id} SQL budget");
        assertStored(id);
    }

    private static org.hibernate.stat.Statistics statistics() {
        return app.getBean(EntityManagerFactory.class).unwrap(SessionFactory.class).getStatistics();
    }

    private void assertStored(UUID id) throws SQLException {
        var sql = "SELECT name, created_at, updated_at FROM partner WHERE id = UUID_TO_BIN(?)";
        try (var db = DB.createConnection(""); var statement = db.prepareStatement(sql)) {
            statement.setString(1, id.toString());
            var rows = statement.executeQuery();
            assertTrue(rows.next());
            assertEquals("Partner A", rows.getString(1));
            assertEquals(rows.getTimestamp(2), rows.getTimestamp(3));
        }
    }

    @Test
    void invalidInputAndMissingPartner() throws IOException, InterruptedException {
        assertEquals(400, post(url, "{}").statusCode());
        assertEquals(400, post(url, "{").statusCode());
        assertEquals(400, get("malformed").statusCode());
        assertEquals(404, get(UUID.randomUUID().toString()).statusCode());
    }

    @Test
    void schemaContract() throws SQLException {
        ApplicationIntegrationTest.verifySchema(DB, app);
    }

    private HttpResponse<String> post(String endpoint, String body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(endpoint)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String id) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create(url + "/" + id)).GET().build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
