package harness.ops;

import java.nio.file.*;
import java.util.*;
import static harness.ops.Workspace.*;

public final class HarnessTest {
    public static void run(Workspace w, String filter) throws Exception {
        run(w, filter, null);
    }

    static void run(Workspace w, String filter, Path installation) throws Exception {
        require(Set.of("","contracts","codex","claude").contains(filter), "Unknown suite " + filter);
        if (filter.isEmpty() || filter.equals("contracts")) {
            catalog(w);
            benchmark(w);
            boundaries(w);
            IntegrationContracts.run(w);
            var covered = new HashSet<String>();
            Smoke.observe(covered, "GET /items", 404, "{}", body -> true);
            Smoke.observe(covered, "GET /items", 200, "{}", null);
            require(covered.isEmpty(), "Errors and unchecked responses must not satisfy coverage");
            rejects(() -> Smoke.observe(covered, "GET /items", 200, "{}", body -> false));
            Smoke.observe(covered, "GET /items", 200, "[]", "[]"::equals);
            Smoke.requireCoverage(Set.of("GET /items"), covered);
            var routes = Set.of("POST /partners","GET /partners/preview");
            rejects(() -> Smoke.requireCoverage(routes,Set.of("POST /partners","GET /partners/{id}")));
            Smoke.requireCoverage(routes,routes);
            var get = "GET /partners/{id} -> PartnerController.find";
            var preview = "GET /partners/{id} -> PartnerController.preview";
            rejects(() -> Smoke.requireCoverage(Set.of(get,preview), Set.of(get)));
            Smoke.requireCoverage(Set.of(get,preview),Set.of(get,preview));
            w.temporary(false, HookTest::changes);
            if (w.read("README.md").contains("<!-- template:start -->")) w.temporary(false, copy -> template(copy, installation));
            System.out.println("Catalog, diagnostics, domain reminders and template verified");
        }
        for (var agent : List.of("codex","claude")) if (filter.isEmpty() || filter.equals(agent)) {
            w.temporary(true, copy -> new HookTest(copy,agent).verify());
            System.out.println(agent + " Stop verified");
        }
    }

    private static void boundaries(Workspace w) throws Exception {
        w.temporary(false, copy -> {
            var path = "fixture/src/test/java/boundary/Probe.java";
            var file = Set.of(copy.path(path).toFile());
            var prefix = "package boundary; class Probe { void test() { ";
            var nested = "if (true) { if (true) { if (true) { ";
            copy.write(path, prefix + nested + "java.util.Optional<String> x = java.util.Optional.empty(); } } } } }");
            harness.SourceRules.verify(file);
            copy.write(path, prefix + nested + "if (true) { return; } } } } } }");
            try {
                harness.SourceRules.verify(file);
                throw new AssertionError("Reject test nesting at depth four");
            } catch (IllegalStateException failure) {
                require(failure.getMessage().contains("Flatten nested"), failure.getMessage());
            }
        });
    }

    private static void benchmark(Workspace w) throws Exception {
        Benchmark.run(w,"");
        var rows = new ArrayList<Map<String,Object>>();
        for (var item : (List<?>) w.json("config/benchmark/tasks.json")) {
            rows.add(Map.of("id",((Map<?,?>)item).get("id"),"firstPass",false,"finalPass",true,"interventions",0,
                    "seconds",5,"tokens",1,"extraFiles",0,"policyEdits",0,"evidence","fixture"));
        }
        require(Benchmark.score(rows).get("recovered").equals(6L),"Check self-correction count");
        rows.removeLast();
        rejects(() -> Benchmark.score(rows));
        rows.add(rows.getFirst());
        rejects(() -> Benchmark.score(rows));
    }

    static String commit(Workspace w) throws Exception {
        w.exec("git","init","-q");
        w.exec("git","add",".");
        w.exec("git","-c","user.name=fixture","-c","user.email=test@example.invalid","commit","-qm","fixture");
        return w.exec("git","rev-parse","HEAD").strip();
    }

    private static void rejects(RunnableCheck check) throws Exception {
        try { check.run(); }
        catch (IllegalStateException expected) { return; }
        throw new AssertionError("Unexpected success");
    }

    interface RunnableCheck { void run() throws Exception; }

    private static void catalog(Workspace w) throws Exception {
        var catalog = new Catalog(w,"");
        for (var rule : catalog.rules.values()) {
            var copy = new HashMap<>(catalog.rules);
            copy.remove(rule.id());
            rejects(() -> Catalog.validate(w,copy));
            copy.put(rule.id(),new Catalog.Rule(rule.id(),rule.label(),rule.check(),"other",rule.valid(),rule.fix()));
            rejects(() -> Catalog.compare(catalog.rules,copy));
            if ("Stop".equals(rule.check())) continue;
            var diagnostic = "ref".equals(rule.label()) ? "injected Clock" : rule.diagnostic();
            require(Agent.diagnose(diagnostic,catalog,"fastCheck").stream()
                    .anyMatch(i -> i.id().equals(rule.id()) || i.related().contains(rule.id())), rule.id());
        }
        var file = Files.createTempFile("events-", ".log");
        try {
            Files.writeString(file,"{\"message\":\"private\",\"requestId\":\"one\",\"password\":\"private\"}");
            require(Smoke.events(file).equals(List.of(Map.of("requestId","one"))),"Redact private fields");
        } finally { Files.delete(file); }
    }

    private static void template(Workspace w, Path installation) throws Exception {
        commit(w);
        var files = w.exec("git","ls-files","-z").split("\0");
        String own = PROJECT+"-storage-db/src/main/resources/db/migration/V1__first.sql";
        w.write(own,"SELECT 1;");
        w.temporary(true, example -> {
            require(Files.notExists(example.path(own)), "Isolate service migrations");
            require(Files.exists(example.path(own.replace("first","create_partner"))), "Missing example migration");
            require(Files.exists(example.path(API+"/src/main/java/"+BASE+"/partner/presentation/PartnerController.java")), "Missing example API");
        });
        Files.delete(w.path(own));
        w.exec("git","remote","add","origin","https://github.com/raw-anvil/"+PROJECT+".git");
        rejects(() -> Initialize.run(w,"crm","io.example"));
        w.exec("git","remote","set-url","origin","git@github.com:example/crm.git");
        rejects(() -> Initialize.run(w,"../oops","io.example"));
        rejects(() -> Initialize.run(w,"crm","com.class.crm"));
        require(w.exec("git","status","--porcelain").isEmpty(),"Initialization changed files");
        w.write("scratch","keep");
        rejects(() -> Initialize.run(w,"crm","io.example"));
        require("keep".equals(w.read("scratch")),"Lost scratch");
        Files.delete(w.path("scratch"));
        w.exec("./gradlew","initProject","-PprojectName=crm","-PbasePackage=io.example.customer.app");
        for (String path : files) {
            if (!path.startsWith(PROJECT+"-") && !path.startsWith("example/"+PROJECT+"-")) continue;
            String dest = path.replace(PROJECT+"-","crm-").replace(BASE,"io/example/customer/app");
            require(Files.notExists(w.path(path)) && Files.isRegularFile(w.path(dest)),dest);
            if (dest.contains("/resources/")) require(w.read(dest).equals(w.exec("git","show","HEAD:"+path)),dest);
            require(!dest.startsWith("crm-") || !(dest.contains("Partner") || dest.endsWith(".sql")),dest);
        }
        require(w.read(".github/CODEOWNERS").contains("@example"),"Check generated ownership");
        w.exec("git","add","-A");
        for (var name : w.exec("git","ls-files","-z").split("\0")) {
            if (name.endsWith(".jar")) continue;
            var text = w.read(name);
            for (var token : List.of(PROJECT, PACKAGE, BASE, "@"+"raw-anvil"))
                require(!text.contains(token), "Stale template token " + token + " in " + name);
        }
        String migration = "crm-storage-db/src/main/resources/db/migration/V1__first.sql";
        w.write(migration,"SELECT 1;");
        if (installation == null) {
            System.out.println(w.exec("./gradlew", "exampleFastCheck", "--console=plain"));
        } else {
            System.out.println(w.exec("java", "--enable-native-access=ALL-UNNAMED", "-cp",
                    installation.resolve("lib/*").toString(), "build-logic/src/main/java/harness/ops/Verify.java",
                    "exampleFastCheck"));
        }
        require(Files.isRegularFile(w.path(migration)),migration);
    }
}
