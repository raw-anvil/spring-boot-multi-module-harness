package com.rawanvil.harness;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    Filter requestLogging() {
        return (request, response, chain) -> {
            var http = (HttpServletResponse) response;
            try (var scope = requestContext(http)) {
                chain.doFilter(request, response);
                LoggerFactory.getLogger(Application.class).info("HTTP {}", http.getStatus());
            }
        };
    }

    private MDC.MDCCloseable requestContext(HttpServletResponse response) {
        var id = UUID.randomUUID().toString();
        response.setHeader("X-Request-ID", id);
        return MDC.putCloseable("requestId", id);
    }
}
