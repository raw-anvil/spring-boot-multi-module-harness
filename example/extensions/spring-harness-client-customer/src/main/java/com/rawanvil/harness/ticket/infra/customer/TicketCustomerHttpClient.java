package com.rawanvil.harness.ticket.infra.customer;

import com.rawanvil.harness.ticket.application.command.TicketCustomerClient;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile("extension-demo")
public class TicketCustomerHttpClient implements TicketCustomerClient {
    private final RestClient http;

    public TicketCustomerHttpClient(RestClient http) {
        this.http = http;
    }

    public String topic(String ticket) {
        var text = http.get().uri("/tickets/{id}", ticket).retrieve().body(String.class);
        if (text == null || text.isBlank()) {
            throw new IllegalStateException("Missing ticket topic");
        }
        return text;
    }
}
