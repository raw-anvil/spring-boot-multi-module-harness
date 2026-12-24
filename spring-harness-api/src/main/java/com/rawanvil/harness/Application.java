package com.rawanvil.harness;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import java.util.TreeSet;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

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
            var started = System.nanoTime();
            var http = (HttpServletResponse) response;
            try (var scope = requestContext(http)) {
                trace(new Exchange((HttpServletRequest) request, http, started), chain);
            }
        };
    }

    private record Exchange(HttpServletRequest request, HttpServletResponse response, long started) {
        private String handlerName() {
            var handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
            return handler instanceof HandlerMethod method ? method.getMethod().toString() : "unmapped";
        }

        void log(String failure) {
            var route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            var status = failure.isEmpty() ? response.getStatus() : 500;
            LoggerFactory.getLogger(Application.class).atInfo().addKeyValue("method", request.getMethod())
                    .addKeyValue("handler", handlerName())
                    .addKeyValue("route", java.util.Objects.toString(route, "unmapped"))
                    .addKeyValue("durationMs", (System.nanoTime() - started) / 1_000_000)
                    .addKeyValue("exceptionType", failure).addKeyValue("status", status).log("HTTP {}", status);
        }
    }

    private void trace(Exchange exchange, jakarta.servlet.FilterChain chain)
            throws java.io.IOException, jakarta.servlet.ServletException {
        try {
            chain.doFilter(exchange.request(), exchange.response());
        } catch (RuntimeException | java.io.IOException | jakarta.servlet.ServletException failure) {
            exchange.log(failure.getClass().getName());
            throw failure;
        }
        exchange.log("");
    }

    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty("harness.verify")
    ApplicationRunner endpoints(RequestMappingHandlerMapping mapping) {
        return args -> publish(mapping);
    }

    private void publish(RequestMappingHandlerMapping mapping) {
        var routes = new TreeSet<String>();
        mapping.getHandlerMethods().forEach((info, handler) -> {
            if (handler.getBeanType().getPackageName().startsWith("com.rawanvil.harness.")) {
                collect(routes, info, handler);
            }
        });
        LoggerFactory.getLogger(Application.class).info("Harness endpoints {}", String.join("|", routes));
    }

    private void collect(Set<String> routes, org.springframework.web.servlet.mvc.method.RequestMappingInfo info,
            HandlerMethod handler) {
        var methods = info.getMethodsCondition().getMethods();
        if (methods.isEmpty()) {
            throw new IllegalArgumentException("Specify an HTTP method for " + info);
        }
        info.getPatternValues().forEach(path -> methods.forEach(method ->
                routes.add(method.name() + " " + path + " -> " + handler.getMethod())));
    }

    private MDC.MDCCloseable requestContext(HttpServletResponse response) {
        var id = UUID.randomUUID().toString();
        response.setHeader("X-Request-ID", id);
        return MDC.putCloseable("requestId", id);
    }
}
