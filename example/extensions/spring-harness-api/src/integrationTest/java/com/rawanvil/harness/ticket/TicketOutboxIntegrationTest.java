package com.rawanvil.harness.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.rawanvil.harness.Application;
import com.rawanvil.harness.ticket.application.command.TicketDraftRun;
import com.rawanvil.harness.ticket.application.command.TicketLease;
import com.rawanvil.harness.ticket.application.command.TicketOutboxQueue;
import com.rawanvil.harness.ticket.application.command.TicketQueue;
import com.rawanvil.harness.ticket.application.command.TicketReviewRun;
import com.rawanvil.harness.ticket.application.command.TicketSelection;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.testcontainers.mysql.MySQLContainer;

class TicketOutboxIntegrationTest {
    @Test
    void completionLinksOnlyTheClaimedJob() throws SQLException {
        jobs.publish(List.of("first", "second"));
        var lease = jobs.claim();
        assertEquals("first", lease.ticket());
        jobs.complete(lease, "expected draft");
        assertEquals(1, count("ticket_outbox"));
        assertEquals(1, count("""
                ticket_job j JOIN ticket_outbox o ON j.job_id = o.job_id
                WHERE j.job_id = %d AND j.ticket = 'first' AND o.ticket = 'first'
                AND j.completed_at IS NOT NULL AND j.draft = 'expected draft'
                AND o.draft = 'expected draft' AND o.sent_at IS NULL
                """.formatted(lease.sequence())));
        assertEquals(1, count("""
                ticket_job WHERE ticket = 'second' AND draft IS NULL AND completed_at IS NULL
                AND lease_token IS NULL AND attempts = 0
                """));
    }

    @Test
    void batchBoundaryIsAtomic() throws SQLException {
        var ids = java.util.stream.IntStream.rangeClosed(1, 101).mapToObj(i -> "id-" + i).toList();
        var tooMany = new TicketSelection(ids);
        assertThrows(IllegalArgumentException.class, () -> app.publishEvent(tooMany));
        assertEquals(0, count("ticket_job"));
        app.publishEvent(new TicketSelection(ids.subList(0, 100)));
        assertEquals(100, count("ticket_job"));
        assertEquals(1, count("ticket_job WHERE ticket = 'id-100'"));
        assertEquals(0, count("ticket_job WHERE ticket = 'id-101'"));
    }

    private static final MySQLContainer DB = new MySQLContainer("mysql:8.0.46");
    private static final ConcurrentHashMap<String, String> INBOX = new ConcurrentHashMap<>();
    private static HttpServer server;
    private static ConfigurableApplicationContext app;
    private TicketQueue jobs;
    private TicketOutboxQueue events;

    @BeforeAll
    static void start() throws IOException {
        DB.withTmpFs(java.util.Map.of("/var/lib/mysql", "rw"));
        DB.start();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/tickets/T1", e -> respond(e, 200, "refund"));
        server.createContext("/draft", e -> respond(e, 200, "Review refund"));
        server.createContext("/review", TicketOutboxIntegrationTest::review);
        server.start();
        launch();
    }

    private static void launch() {
        var client = RestClient.create("http://127.0.0.1:" + server.getAddress().getPort());
        app = new SpringApplicationBuilder(Application.class).profiles("extension-demo")
                .initializers(ctx -> ctx.getBeanFactory().registerSingleton("ticketHttp", client))
                .run("--server.port=0", "--spring.datasource.url=" + DB.getJdbcUrl(),
                        "--spring.datasource.username=" + DB.getUsername(),
                        "--spring.datasource.password=" + DB.getPassword());
    }

    private static void review(HttpExchange exchange) throws IOException {
        var key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
        var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (INBOX.putIfAbsent(key, body) == null) {
            respond(exchange, 503, "lost acknowledgement");
            return;
        }
        respond(exchange, 200, "accepted");
    }

    private static void respond(HttpExchange exchange, int status, String content) throws IOException {
        try (exchange) {
            var bytes = content.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
        if (server != null) {
            server.stop(0);
        }
        DB.stop();
    }

    @BeforeEach
    void reset() throws SQLException {
        update("DELETE FROM ticket_outbox");
        update("DELETE FROM ticket_job");
        jobs = app.getBean(TicketQueue.class);
        events = app.getBean(TicketOutboxQueue.class);
    }

    @Test
    void resumesAfterRestartAndRetriesWithSameKey() throws SQLException {
        app.publishEvent(new TicketSelection(List.of("T1")));
        app.publishEvent(new TicketDraftRun(1));
        assertEquals(1, count("ticket_job WHERE completed_at IS NOT NULL AND draft = 'Review refund'"));
        assertEquals(1, count("ticket_outbox WHERE sent_at IS NULL"));
        assertTrue(INBOX.isEmpty());
        app.close();
        launch();
        retryDelivery();
    }

    private void retryDelivery() throws SQLException {
        assertThrows(RestClientResponseException.class, () -> app.publishEvent(new TicketReviewRun(1)));
        assertEquals(1, count("ticket_outbox WHERE retry_at > UTC_TIMESTAMP(6) AND sent_at IS NULL"));
        var relay = app.getBean(TicketOutboxQueue.class);
        assertThrows(NoSuchElementException.class, relay::claim);
        update("UPDATE ticket_outbox SET retry_at = UTC_TIMESTAMP(6)");
        app.publishEvent(new TicketReviewRun(1));
        assertEquals(1, count("ticket_outbox WHERE sent_at IS NOT NULL AND attempts = 2"));
        assertEquals(1, INBOX.size());
        assertThrows(NoSuchElementException.class, relay::claim);
    }

    @Test
    void logsJobWithoutCustomerData() {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(TicketLease.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            jobs.publish(List.of("private-ticket"));
            assertThrows(RestClientResponseException.class, () -> app.publishEvent(new TicketDraftRun(1)));
            assertFailureLog(logs.list.getFirst());
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }

    private void assertFailureLog(ch.qos.logback.classic.spi.ILoggingEvent event) {
        var fields = event.getKeyValuePairs().stream()
                .collect(java.util.stream.Collectors.toMap(pair -> pair.key, pair -> pair.value));
        assertEquals(java.util.Set.of("jobId", "operation", "attempt", "durationMs", "result"), fields.keySet());
        assertEquals("ticket.draft.create", fields.get("operation"));
        assertEquals(1, fields.get("attempt"));
        assertEquals("FAILED", fields.get("result"));
        assertFalse((fields.toString() + event.getFormattedMessage()).contains("private-ticket"));
    }

    @Test
    void oneWinner() throws Exception {
        jobs.publish(List.of("T1"));
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> compete(gate));
            var second = pool.submit(() -> compete(gate));
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, count("ticket_job WHERE attempts = 1 AND claimed_at IS NOT NULL"));
    }

    private boolean compete(CyclicBarrier gate) throws Exception {
        gate.await(10, TimeUnit.SECONDS);
        try {
            jobs.claim();
            return true;
        } catch (NoSuchElementException empty) {
            return false;
        }
    }

    @Test
    void rejectsStaleOwners() throws SQLException {
        jobs.publish(List.of("T1"));
        var old = jobs.claim();
        expire();
        var fresh = jobs.claim();
        assertFalse(jobs.fail(old));
        assertThrows(IllegalStateException.class, () -> jobs.complete(old, "late"));
        assertFalse(jobs.fail(new TicketLease(fresh.sequence(), "T1", fresh.token(),
                fresh.claimedAt().minusDays(1), 2)));
        assertFalse(jobs.fail(new TicketLease(fresh.sequence(), "T1", old.token(), fresh.claimedAt(), 2)));
        jobs.complete(fresh, "ok");
        checkRelayOwnership();
    }

    private void checkRelayOwnership() throws SQLException {
        var stale = events.claim().lease();
        update("UPDATE ticket_outbox SET lease_until = UTC_TIMESTAMP(6)");
        var current = events.claim().lease();
        assertFalse(events.fail(stale));
        assertThrows(IllegalStateException.class, () -> events.acknowledge(stale));
        events.acknowledge(current);
        assertEquals(1, count("ticket_outbox WHERE sent_at IS NOT NULL"));
    }

    @Test
    void lastCrashBecomesTerminal() throws SQLException {
        jobs.publish(List.of("T1"));
        for (int attempt = 0; attempt < 3; attempt++) {
            jobs.claim();
            expire();
        }
        assertThrows(NoSuchElementException.class, jobs::claim);
        assertEquals(1, count("ticket_job WHERE failed_at IS NOT NULL AND attempts = 3"));
    }

    @Test
    void limitsRetries() throws SQLException {
        jobs.publish(List.of("T1"));
        for (int attempt = 0; attempt < 3; attempt++) {
            assertTrue(jobs.fail(jobs.claim()));
            assertThrows(NoSuchElementException.class, jobs::claim);
            update("UPDATE ticket_job SET retry_at = UTC_TIMESTAMP(6) WHERE failed_at IS NULL");
        }
        assertEquals(1, count("ticket_job WHERE failed_at IS NOT NULL AND retry_at IS NULL AND attempts = 3"));
        assertThrows(NoSuchElementException.class, jobs::claim);
    }

    @Test
    void rollsBackWhenOutboxRejectsInsert() throws SQLException {
        assertThrows(RuntimeException.class, () -> jobs.publish(List.of("T1", "")));
        assertEquals(0, count("ticket_job"));
        jobs.publish(List.of("T1"));
        var lease = jobs.claim();
        update("INSERT INTO ticket_outbox(job_id,ticket,draft) SELECT job_id,ticket,'first' FROM ticket_job");
        var error = assertThrows(RuntimeException.class, () -> jobs.complete(lease, "second"));
        assertTrue(error.getMessage().contains("Duplicate"));
        assertEquals(1, count("ticket_job WHERE completed_at IS NULL AND draft IS NULL"));
        assertTrue(jobs.fail(lease));
    }

    private void expire() throws SQLException {
        update("UPDATE ticket_job SET lease_until = UTC_TIMESTAMP(6)");
    }

    private void update(String sql) throws SQLException {
        try (var db = DB.createConnection(""); var statement = db.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private int count(String from) throws SQLException {
        try (var db = DB.createConnection(""); var statement = db.createStatement();
                var rows = statement.executeQuery("SELECT COUNT(*) FROM " + from)) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
