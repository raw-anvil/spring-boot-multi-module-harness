package harness.ops;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static harness.ops.Workspace.*;

public final class Regression {
    private final Workspace source;
    private final Catalog catalog;
    private final Path home;
    private final Path installation;

    public Regression(Workspace source, Path home, Path installation) throws Exception {
        this.source = source;
        this.home = home;
        this.installation = installation;
        catalog = new Catalog(source, "");
    }

    public void run(String lane) throws Exception {
        var lanes = lane.isBlank() ? Catalog.LANES.keySet() : Set.of(lane);
        require(Catalog.LANES.keySet().containsAll(lanes), "Unknown regression lane: " + lane);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = new ArrayList<Callable<Void>>();
            for (var name : lanes) tasks.add(() -> {
                long start = System.nanoTime();
                source.temporary(!name.equals("example"), w -> execute(w, name, lanes.size() > 1));
                System.out.printf("%s: %.2fs%n",name,(System.nanoTime()-start)/1e9);
                return null;
            });
            for (var future : pool.invokeAll(tasks)) future.get();
        }
        if (lane.isBlank()) System.out.println("Regression passed: 80 original + 13 review + 34 naming + 3 example = 130/130");
    }

    private Map<String,String> environment(Workspace w, String name, boolean parallel) throws Exception {
        var env = new HashMap<String,String>();
        env.put("CLAUDE_PROJECT_DIR", w.root().toString());
        env.put("JAVA_TOOL_OPTIONS", System.getenv().getOrDefault("JAVA_TOOL_OPTIONS","")
                + " -XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=3");
        if (parallel && !name.equals("build")) {
            var cache = Files.createDirectories(source.path(".gradle/regression/" + name));
            for (var file : List.of("wrapper","jdks","init.d","init.gradle","init.gradle.kts","gradle.properties")) {
                var target = home.resolve(file);
                var link = cache.resolve(file);
                if (Files.isSymbolicLink(link)) require(Files.readSymbolicLink(link).equals(target), "Stale " + link);
                else if (Files.exists(target) && !Files.exists(link)) Files.createSymbolicLink(link,target);
            }
            env.put("GRADLE_USER_HOME",cache.toString());
        }
        return env;
    }

    private void execute(Workspace w, String name, boolean parallel) throws Exception {
        var env = environment(w,name,parallel);
        Files.writeString(w.path("gradle.properties"), "\norg.gradle.workers.max=3\norg.gradle.caching=true\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        Files.writeString(w.path("build-logic/src/main/kotlin/harness.java.gradle.kts"), """

                tasks.configureEach {
                    if (this !is JavaCompile) {
                        outputs.doNotCacheIf("Always execute regression verification") { true }
                    }
                }
                """, StandardOpenOption.APPEND);
        var seen = new HashSet<String>();
        try (var build = new FixtureBuild(w,env,installation,home)) {
            if (name.equals("build")) {
                Workspace.copy(w.path(Catalog.DIRECTORY + "fixtures/allowed"), w.root(), false);
                var baseline = build.run("fastCheck");
                require(baseline.code()==0,baseline.output());
            }
            var batch = new ProbeBatch(w, catalog, env);
            for (var mutation : Mutation.load(w,name)) {
                for (var id : mutation.checks().keySet())
                    require(catalog.rules.containsKey(id) && id.startsWith(Catalog.LANES.get(name)+"-") && seen.add(id),
                            "Unexpected or duplicate case " + id);
                if (!batch.prepare(mutation)) mutation.exercise(w,env,catalog,build);
            }
            batch.verify();
        }
        for (var rule : catalog.rules.values()) {
            if (!rule.id().startsWith(Catalog.LANES.get(name)+"-")) continue;
            require(seen.contains(rule.id()), "Missing case " + rule.id());
            System.out.println("VERIFIED [" + rule.id() + "] " + rule.check() + " / " + rule.label());
        }
    }
}
