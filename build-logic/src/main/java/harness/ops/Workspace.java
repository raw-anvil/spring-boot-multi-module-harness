package harness.ops;

import groovy.json.JsonOutput;
import groovy.json.JsonSlurper;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.TimeUnit;

public record Workspace(Path root) {
    static final String PROJECT = "spring-harness";
    static final String PACKAGE = "com.rawanvil.harness";
    static final String API = PROJECT + "-api";
    static final List<String> MODULES = List.of(API, PROJECT + "-domain", PROJECT + "-application", PROJECT + "-storage-db");
    static final String BASE = PACKAGE.replace('.', '/');
    static final Set<String> SHARED = Set.of(
            API + "/src/main/java/" + BASE + "/Application.java",
            API + "/src/main/resources/application.yml",
            API + "/src/test/java/" + BASE + "/architecture/ArchitectureTest.java",
            API + "/src/integrationTest/java/" + BASE + "/ApplicationIntegrationTest.java");

    static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    Path path(String name) {
        var result = root.resolve(name).normalize();
        require(result.startsWith(root), "Outside workspace: " + name);
        return result;
    }

    String read(String name) throws IOException { return Files.readString(path(name)); }

    void write(String name, String body) throws IOException {
        Files.createDirectories(path(name).getParent());
        Files.writeString(path(name), body);
    }

    Object json(String name) throws IOException { return new JsonSlurper().parseText(read(name)); }

    void report(String name, Object data) throws IOException {
        write("build/reports/harness/" + name + ".json", JsonOutput.prettyPrint(JsonOutput.toJson(data)));
    }

    record Result(int code, String output) {}

    Result run(List<String> args, Map<String,String> env, String input) throws Exception {
        Path log = Files.createTempFile("harness-", ".log");
        try {
            var builder = new ProcessBuilder(args).directory(root.toFile()).redirectErrorStream(true)
                    .redirectOutput(log.toFile());
            builder.environment().putAll(env);
            var process = builder.start();
            try {
                try (var stdin = process.getOutputStream()) {
                    if (!input.isEmpty()) stdin.write(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                require(process.waitFor(300, TimeUnit.SECONDS), "Timeout: " + args);
                return new Result(process.exitValue(), Files.readString(log));
            } finally {
                if (process.isAlive()) {
                    process.descendants().forEach(ProcessHandle::destroy);
                    process.destroyForcibly();
                }
            }
        } finally {
            Files.deleteIfExists(log);
        }
    }

    String exec(String... args) throws Exception {
        var result = run(List.of(args), Map.of(), "");
        require(result.code == 0, result.output);
        return result.output;
    }

    static void remove(Path directory) throws IOException {
        try (var files = Files.walk(directory)) {
            for (var item : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(item);
        }
    }

    interface Action { void run(Workspace project) throws Exception; }

    void temporary(boolean example, Action action) throws Exception {
        var parent = Files.createTempDirectory("harness-");
        try {
            var copy = parent.resolve("test project");
            copy(root, copy, example);
            if (example) {
                var overlay = copy.resolve("example");
                for (var module : MODULES) copy(overlay.resolve(module), copy.resolve(module), false);
                copy(overlay.resolve("docs"), copy.resolve("docs"), false);
                copy(overlay.resolve("build-logic"), copy.resolve("build-logic"), false);
            }
            action.run(new Workspace(copy));
        } finally {
            remove(parent);
        }
    }

    static void copy(Path from, Path to, boolean isolate) throws IOException {
        var excluded = Set.of(".git", ".gradle", ".kotlin", "build", ".idea", ".env");
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (excluded.contains(dir.getFileName().toString())) return FileVisitResult.SKIP_SUBTREE;
                Files.createDirectories(to.resolve(from.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                var name = from.relativize(file).toString();
                boolean source = MODULES.stream().anyMatch(m -> name.startsWith(m + "/src/"));
                if (isolate && (source && !SHARED.contains(name) || name.startsWith("docs/domain/")))
                    return FileVisitResult.CONTINUE;
                if (attrs.isRegularFile() && !excluded.contains(file.getFileName().toString()))
                    Files.copy(file, to.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public void example(String task) throws Exception {
        temporary(true, project -> {
            Extensions.install(project);
            if (task.equals("run")) {
                var process = new ProcessBuilder("./gradlew", ":" + API + ":bootRun", "--args=--spring.profiles.active=local")
                        .directory(project.root.toFile()).inheritIO().start();
                try { require(process.waitFor() == 0, "Example failed"); }
                finally { process.destroy(); }
            } else {
                var args = new ArrayList<>(List.of("./gradlew", task.startsWith("check") ? "--max-workers=3" : "--max-workers=2",
                        "--console=plain", "--continue"));
                if (task.equals("fastCheck") && System.getenv("HARNESS_REGRESSION_NESTED") != null)
                    args.add("-Dorg.gradle.jvmargs=-Xmx1g -XX:ActiveProcessorCount=3 -XX:+UseParallelGC -Dharness.nested=true");
                args.addAll(List.of(task.split(" ")));
                System.out.println(project.exec(args.toArray(String[]::new)));
                if (args.contains("check") || args.contains("fastCheck")) Extensions.verify(project);
            }
        });
    }
}
