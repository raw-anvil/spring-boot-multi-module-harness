package com.rawanvil.harness.supportcase.infra.customer;

import com.rawanvil.harness.supportcase.application.command.CustomerLookup;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile("extension-demo")
public class CustomerHttpAdapter implements CustomerLookup {
    private final RestClient http;

    public CustomerHttpAdapter(RestClient http) {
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
