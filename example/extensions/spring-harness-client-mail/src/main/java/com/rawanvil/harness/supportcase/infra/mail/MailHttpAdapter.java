package com.rawanvil.harness.supportcase.infra.mail;

import com.rawanvil.harness.supportcase.application.command.ReviewMailbox;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@Profile("extension-demo")
public class MailHttpAdapter implements ReviewMailbox {
    private final RestClient http;

    public MailHttpAdapter(RestClient http) {
        this.http = http;
    }

    public void submit(String ticket, String draft) {
        http.post().uri("/review").header("Idempotency-Key", ticket).body(draft).retrieve().toBodilessEntity();
    }
}
