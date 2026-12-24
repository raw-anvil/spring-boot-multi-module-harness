package harness.ops;

import java.util.*;
import java.nio.file.*;
import static harness.ops.Workspace.*;

record Mutation(String task, List<Map<String,String>> changes, Map<String,String> checks) {
    static List<Mutation> load(Workspace w, String lane) throws Exception {
        var result = new ArrayList<Mutation>();
        for (var item : (List<?>) w.json(Catalog.DIRECTORY + lane + ".json")) {
            var row = (Map<?,?>) item;
            var files = new ArrayList<Map<String,String>>();
            for (var change : (List<?>) row.get("changes")) files.add(strings(change));
            var checks = strings(row.get("checks"));
            require(!checks.isEmpty() && !files.isEmpty(), "Empty mutation " + item);
            result.add(new Mutation(row.get("task").toString(), files, checks));
        }
        return result;
    }

    private static Map<String,String> strings(Object object) {
        var result = new LinkedHashMap<String,String>();
        ((Map<?,?>) object).forEach((k,v) -> result.put(k.toString(), v.toString()));
        return result;
    }

    Map<String,String> apply(Workspace w) throws Exception {
        var before = new LinkedHashMap<String,String>();
        for (var change : changes) {
            var path = change.get("path");
            var old = Files.exists(w.path(path)) ? w.read(path) : null;
            require(!before.containsKey(path) && (old == null) == change.containsKey("create"), "Unexpected file: " + path);
            before.put(path, old);
            if (change.containsKey("delete")) {
                Files.delete(w.path(path));
                continue;
            }
            var text = change.get("create");
            if (change.containsKey("append")) text = old + change.get("append");
            if (change.containsKey("before")) text = old.replace(change.get("before"), change.get("after"));
            require(text != null && !text.equals(old), "Mutation did not change " + path + " " + checks);
            w.write(path,text);
        }
        return before;
    }

    void exercise(Workspace w, Map<String,String> env, Catalog catalog, FixtureBuild build) throws Exception {
        boolean hook = task.equals("hook") || task.equals("committedHook");
        if (hook && !Files.exists(w.path(".git"))) HarnessTest.commit(w);
        if (checks.containsKey("BUILD-003")) Files.createDirectories(w.path("extra"));
        var original = apply(w);
        if (task.equals("committedHook")) HarnessTest.commit(w);
        try {
            var result = hook ? w.run(List.of(".claude/hooks/stop-check.sh"), env, "{}") : build.run(task);
            var output = result.output();
            if (checks.containsKey("EX-003")) {
                require(Files.isRegularFile(w.path("build/reports/harness/check.json")), output);
                var report = (Map<?,?>) w.json("build/reports/harness/check.json");
                require("exampleFastCheck".equals(report.get("task")) && Boolean.FALSE.equals(report.get("passed")),
                        "Stop must report exampleFastCheck failure: " + report);
            }
            require(result.code() == (hook ? 2 : 1), "Unexpected exit for " + checks + "\n" + output);
            for (var entry : checks.entrySet()) {
                var rule = catalog.rules.get(entry.getKey());
                boolean found = output.lines().anyMatch(line ->
                        line.contains(entry.getValue()) && line.contains(rule.diagnostic())
                        && (!rule.label().startsWith("IllegalToken-") || line.contains(rule.label().substring(13))));
                if (rule.label().equals("pmd")) found &= output.contains("AvoidDeeplyNestedIfStmts");
                require(found, "Missing diagnostic " + rule + "\n" + output);
            }
        } finally {
            for (var file : original.entrySet()) {
                if (file.getValue() == null) Files.deleteIfExists(w.path(file.getKey()));
                else w.write(file.getKey(),file.getValue());
            }
        }
    }
}
