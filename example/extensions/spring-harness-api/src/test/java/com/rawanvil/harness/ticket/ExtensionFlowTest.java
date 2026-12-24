package com.rawanvil.harness.ticket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.rawanvil.harness.ticket.application.command.TicketDraftRun;
import com.rawanvil.harness.ticket.application.command.TicketOutboxQueue;
import com.rawanvil.harness.ticket.application.command.TicketQueue;
import com.rawanvil.harness.ticket.application.command.TicketReviewRun;
import com.rawanvil.harness.ticket.application.command.TicketSelection;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

class ExtensionFlowTest {
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final ConcurrentHashMap<String, String> inbox = new ConcurrentHashMap<>();
    private final AtomicInteger attempts = new AtomicInteger();
    private HttpServer server;
    private volatile String draft = "Review refund";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/tickets/T1", exchange -> respond(exchange, 200, "refund"));
        server.createContext("/draft", exchange -> respond(exchange, 200, draft + ":" + body(exchange)));
        server.createContext("/review", this::review);
        server.start();
        context.getEnvironment().setActiveProfiles("extension-demo");
        context.registerBean(RestClient.class, this::client);
        var store = new TicketTestStore();
        context.registerBean(TicketQueue.class, () -> store);
        context.registerBean(TicketOutboxQueue.class, store::outbox);
        var root = "com.rawanvil.harness.ticket.";
        context.scan(root + "application", root + "batch", root + "worker",
                root + "infra.ai", root + "infra.customer", root + "infra.mail");
        context.refresh();
    }

    private RestClient client() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(2000);
        var base = "http://127.0.0.1:" + server.getAddress().getPort();
        return RestClient.builder().baseUrl(base).requestFactory(factory).build();
    }

    @AfterEach
    void stop() {
        context.close();
        server.stop(0);
    }

    @Test
    void duplicateDeliveryUsesOneReviewKey() {
        context.publishEvent(new TicketSelection(List.of("T1", "T1")));
        assertEquals(0, attempts.get());
        context.publishEvent(new TicketDraftRun(2));
        assertEquals(0, attempts.get());
        context.publishEvent(new TicketReviewRun(2));
        assertEquals(2, attempts.get());
        assertEquals(1, inbox.size());
        assertEquals("Review refund:refund", inbox.get("T1"));
    }

    @Test
    void missingCustomerStopsDelivery() {
        context.publishEvent(new TicketSelection(List.of("missing")));
        var failure = assertThrows(RestClientResponseException.class, this::processOne);
        assertEquals(404, failure.getStatusCode().value());
        assertEquals(0, attempts.get());
    }

    @Test
    void invalidModelOutputStopsDelivery() {
        draft = "x".repeat(501);
        context.publishEvent(new TicketSelection(List.of("T1")));
        assertThrows(IllegalStateException.class, this::processOne);
        assertThrows(java.util.NoSuchElementException.class, this::processOne);
        assertEquals(0, attempts.get());
    }

    @Test
    void rejectsOversizedBatchBeforePublishing() {
        var batch = new TicketSelection(java.util.Collections.nCopies(101, "T1"));
        assertThrows(IllegalArgumentException.class, () -> context.publishEvent(batch));
        assertThrows(java.util.NoSuchElementException.class, this::processOne);
    }

    private void processOne() {
        context.publishEvent(new TicketDraftRun(1));
    }

    @Test
    void fullBatchFitsEmptyQueue() {
        context.publishEvent(new TicketSelection(java.util.Collections.nCopies(100, "T1")));
        var tickets = context.getBean(TicketQueue.class);
        for (int index = 0; index < 100; index++) {
            assertEquals("T1", tickets.claim().ticket());
        }
        assertThrows(java.util.NoSuchElementException.class, tickets::claim);
    }

    private void review(HttpExchange exchange) throws IOException {
        attempts.incrementAndGet();
        inbox.putIfAbsent(exchange.getRequestHeaders().getFirst("Idempotency-Key"), body(exchange));
        respond(exchange, 200, "accepted");
    }

    private String body(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private void respond(HttpExchange exchange, int status, String text) throws IOException {
        var bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
