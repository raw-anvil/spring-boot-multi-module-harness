package com.rawanvil.harness.ticket.infra.mail;

import com.rawanvil.harness.ticket.application.command.TicketReviewNotifier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile("extension-demo")
public class TicketReviewHttpNotifier implements TicketReviewNotifier {
    private final RestClient http;

    public TicketReviewHttpNotifier(RestClient http) {
        this.http = http;
    }

    public void submit(String ticket, String draft) {
        http.post().uri("/review").header("Idempotency-Key", ticket).body(draft).retrieve().toBodilessEntity();
    }
}
