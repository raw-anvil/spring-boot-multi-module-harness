package com.rawanvil.harness.ticket.infra.ai;

import com.rawanvil.harness.ticket.application.command.TicketDraftClient;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile("extension-demo")
public class TicketDraftHttpClient implements TicketDraftClient {
    private final RestClient http;

    public TicketDraftHttpClient(RestClient http) {
        this.http = http;
    }

    public String draft(String topic) {
        var text = http.post().uri("/draft").body(topic).retrieve().body(String.class);
        if (text == null || invalid(text)) {
            throw new IllegalStateException("Invalid draft");
        }
        return text;
    }

    private boolean invalid(String text) {
        return text.isBlank() || text.length() > 500;
    }
}
