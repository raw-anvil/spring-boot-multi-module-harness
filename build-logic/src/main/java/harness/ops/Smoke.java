package harness.ops;

import groovy.json.JsonSlurper;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import static harness.ops.Workspace.*;

public final class Smoke {
    private final Workspace w;
    private final HttpClient client = HttpClient.newHttpClient();
    private final Set<String> ids = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<String> observed = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private Path log;
    private String container;
    private Process app;
    private ProcessBuilder launcher;
    private String phase = "mysql";
    private String url;
    private int status;
    private int bytes;

    public Smoke(Workspace workspace) { w = workspace; }

    public void run() throws Exception {
        Files.deleteIfExists(w.path("build/reports/harness/verify-failure.json"));
        log = Files.createTempFile("harness-server-", ".log");
        try {
            start();
            Requests.verify(this);
            verifyCoverage();
        } catch (Exception | AssertionError error) {
            Integer rows = null;
            try { rows = Integer.valueOf(sql(Requests.COUNT)); }
            catch (Exception ignored) { }
            var report = new LinkedHashMap<String,Object>();
            report.put("phase",phase);
            report.put("status",status);
            report.put("responseBytes",bytes);
            report.put("rowCount",rows);
            var events = events(log);
            report.put("events",events.subList(Math.max(0,events.size()-10),events.size()));
            w.report("verify-failure",report);
            System.err.println(report);
            throw error;
        } finally {
            try {
                if (app != null) { app.destroy(); if (!app.waitFor(10,TimeUnit.SECONDS)) app.destroyForcibly().waitFor(); }
            } finally {
                Files.deleteIfExists(log);
                if (container != null) w.exec("docker","rm","-fv",container);
            }
        }
    }

    private void start() throws Exception {
        var password = UUID.randomUUID().toString();
        var env = Map.of("MYSQL_USER","harness","MYSQL_DATABASE","harness","MYSQL_PASSWORD",password);
        var started = w.run(List.of("docker","run","-d","--tmpfs","/var/lib/mysql:rw","-p","127.0.0.1::3306","-e","MYSQL_USER",
                "-e","MYSQL_PASSWORD","-e","MYSQL_DATABASE","-e","MYSQL_RANDOM_ROOT_PASSWORD=yes","mysql:8.0.46","--log-bin-trust-function-creators=1"),env,"");
        require(started.code()==0,started.output());
        container = started.output().strip().lines().reduce((a,b)->b).orElseThrow();
        require(container.matches("[a-f0-9]{64}"), "Invalid Docker container ID");
        var port = w.exec("docker","port",container,"3306/tcp").strip().split(":")[1];
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(120);
        while (true) {
            try { if ("1".equals(sql("SELECT 1"))) break; }
            catch (IllegalStateException ignored) { }
            require(System.nanoTime()<deadline,"MySQL readiness timeout");
            Thread.sleep(500);
        }
        phase = "startup";
        var builder = new ProcessBuilder(System.getProperty("java.home")+"/bin/java","-jar",
                API + "/build/libs/harness.jar","--harness.verify=true","--spring.profiles.active=local","--server.address=127.0.0.1","--server.port=0")
                .directory(w.root().toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().put("DB_USER","harness");
        builder.environment().put("DB_PASSWORD",password);
        builder.environment().put("DB_URL","jdbc:mysql://127.0.0.1:"+port+"/harness?sslMode=DISABLED&allowPublicKeyRetrieval=true");
        launcher = builder;
        launch();
    }

    void restart() throws Exception {
        app.destroy();
        if (!app.waitFor(10,TimeUnit.SECONDS)) app.destroyForcibly().waitFor();
        launch();
    }

    private void launch() throws Exception {
        app = launcher.start();
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(90);
        while (app.isAlive() && System.nanoTime()<deadline) {
            var output = Files.readString(log);
            var matcher = Pattern.compile("Tomcat started on port ([0-9]+)").matcher(output);
            if (output.contains("Started Application") && matcher.find()) {
                url = "http://127.0.0.1:"+matcher.group(1);
                return;
            }
            Thread.sleep(200);
        }
        throw new IllegalStateException("Check startup diagnostics in verify-failure.json");
    }

    String rows(String query) throws Exception {
        return w.exec("docker","exec",container,"sh","-c",
                "MYSQL_PWD=\"$MYSQL_PASSWORD\" mysql -h127.0.0.1 -u\"$MYSQL_USER\" \"$MYSQL_DATABASE\" --xml -e \"$1\"",
                "_",query);
    }

    String sql(String query) throws Exception {
        return w.exec("docker","exec",container,"sh","-c",
                "MYSQL_PWD=\"$MYSQL_PASSWORD\" mysql -h127.0.0.1 -u\"$MYSQL_USER\" \"$MYSQL_DATABASE\" -NBe \"$1\"",
                "_",query).strip();
    }

    static List<Map<String,String>> events(Path file) throws IOException {
        var events = new ArrayList<Map<String,String>>();
        for (String line : Files.readAllLines(file)) {
            if (!line.startsWith("{")) continue;
            Object value;
            try { value = new JsonSlurper().parseText(line); }
            catch (RuntimeException incomplete) { continue; }
            if (!(value instanceof Map<?,?> event)) continue;
            var item = new HashMap<String,String>();
            for (String key : List.of("@timestamp","log.level","error.type","requestId"))
                if (event.get(key) instanceof String s && s.matches("[\\w.:+Z-]{1,128}")) item.put(key,s);
            if (event.get("message") instanceof String s && s.matches("HTTP [0-9]{3}")) item.put("message",s);
            for (var key : List.of("route","method","handler","durationMs","status","exceptionType"))
                if (event.containsKey(key)) item.put(key,String.valueOf(event.get(key)));
            events.add(item);
        }
        return events;
    }

    private void verifyCoverage() throws Exception {
        for (var line : Files.readAllLines(log)) {
            if (!line.startsWith("{") || !line.contains("Harness endpoints ")) continue;
            var event = (Map<?,?>) new JsonSlurper().parseText(line);
            var message = String.valueOf(event.get("message"));
            if (!message.startsWith("Harness endpoints ")) continue;
            var routes = new TreeSet<>(List.of(message.substring("Harness endpoints ".length()).split("[|]")));
            routes.remove("");
            requireCoverage(routes,observed);
            System.out.println("Verified API mappings: " + routes);
            return;
        }
        throw new IllegalStateException("Restore the runtime API inventory");
    }

    static void requireCoverage(Set<String> routes, Set<String> covered) {
        var missing = new TreeSet<>(routes);
        missing.removeAll(covered);
        require(missing.isEmpty(),"[API-001] Verify a 2xx outcome with app.verify in Requests.java for " + missing);
    }

    String expect(int expected, String path, String json) throws Exception {
        return expect(expected,json == null ? "GET" : "POST",path,json);
    }

    String expect(int expected, String method, String path, String json) throws Exception {
        return exchange(expected, method, path, json, Map.of(), null);
    }

    interface Outcome { boolean matches(String body) throws Exception; }

    static void observe(Set<String> covered, String route, int status, String body, Outcome outcome) throws Exception {
        if (outcome == null) return;
        require(outcome.matches(body), "Check response and final state for " + route);
        if (status >= 200 && status < 300) covered.add(route);
    }

    String verify(int expected, String method, String path, String json, Outcome outcome) throws Exception {
        return exchange(expected, method, path, json, Map.of(), Objects.requireNonNull(outcome));
    }

    String exchange(int expected, String method, String path, String json, Map<String,String> headersIn,
                    Outcome outcome) throws Exception {
        phase = "http-"+expected;
        var request = HttpRequest.newBuilder(URI.create(url+path)).timeout(Duration.ofSeconds(10));
        if (json != null) request.header("Content-Type","application/json");
        headersIn.forEach(request::header);
        request.method(method,json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        this.status = status;
        bytes = response.body().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        System.out.println("HTTP " + status);
        require(status==expected,"Expected HTTP "+expected);
        var headers = response.headers().allValues("X-Request-ID");
        require(headers.size()==1 && UUID.fromString(headers.getFirst()).toString().equals(headers.getFirst())
                && ids.add(headers.getFirst()),"Return one unique request ID");
        for (int i=0; i<30; i++) {
            for (var e : events(log)) if ( headers.getFirst().equals(e.get("requestId"))
                    && ("HTTP "+status).equals(e.get("message"))) {
                require(method.equals(e.get("method")) && e.containsKey("route")
                        && Integer.toString(status).equals(e.get("status"))
                        && Long.parseLong(e.getOrDefault("durationMs","-1")) >= 0,"Log method, route, status and durationMs");
                observe(observed, method+" "+e.get("route")+" -> "+e.get("handler"), status, response.body(), outcome);
                phase = "storage";
                return response.body();
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("Match request ID and status in structured logs");
    }
}
