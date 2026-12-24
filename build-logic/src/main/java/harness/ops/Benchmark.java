package harness.ops;

import java.util.*;
import static harness.ops.Workspace.*;

public final class Benchmark {
    private static final Set<String> TASKS = Set.of("create","transition","http","delivery","refactor","repair");

    public static void run(Workspace w, String input) throws Exception {
        var tasks = (List<?>) w.json("config/benchmark/tasks.json");
        var remaining = new HashSet<>(TASKS);
        for (var task : tasks) {
            var row = (Map<?,?>) task;
            require(remaining.remove(row.get("id")), "Unexpected benchmark task " + row);
            for (String field : List.of("prompt","acceptance","verify")) text(row,field);
            require(Set.of("check verifyApp","exampleCi").contains(row.get("verify")), "Unknown verification command");
            if (input.isBlank()) System.out.println(row);
        }
        require(remaining.isEmpty(),"Missing tasks " + remaining);
        if (input.isBlank()) return;
        var data = (Map<?,?>) w.json(input);
        var report = score((List<?>) data.get("results"));
        for (var key : List.of("agent","model","base")) report.put(key,text(data,key));
        w.report("benchmark", report);
        System.out.println(report);
    }

    private static String text(Map<?,?> row, String key) {
        require(row.get(key) instanceof String s && !s.isBlank(), "Provide " + key);
        return row.get(key).toString();
    }

    static Map<String,Object> score(List<?> rows) {
        var remaining = new HashSet<>(TASKS);
        var totals = new TreeMap<String,Object>();
        for (var key : List.of("firstPass","finalPass","recovered","seconds","tokens","interventions","extraFiles","policyEdits"))
            totals.put(key,0L);
        for (var item : rows) {
            var row = (Map<?,?>) item;
            require(remaining.remove(row.get("id")), "Unknown or repeated task");
            text(row,"evidence");
            boolean first = flag(row,"firstPass");
            boolean last = flag(row,"finalPass");
            for (var key : totals.keySet()) {
                long count = switch (key) {
                    case "firstPass" -> first ? 1 : 0;
                    case "finalPass" -> last ? 1 : 0;
                    case "recovered" -> !first && last && number(row,"interventions")==0 ? 1 : 0;
                    default -> number(row,key);
                };
                totals.put(key,Math.addExact((long) totals.get(key),count));
            }
        }
        require(remaining.isEmpty(),"Missing evidence for " + remaining);
        totals.put("tasks",rows.size());
        return totals;
    }

    private static boolean flag(Map<?,?> row,String key) {
        require(row.get(key) instanceof Boolean, "Provide boolean " + key);
        return Boolean.TRUE.equals(row.get(key));
    }

    private static long number(Map<?,?> row,String key) {
        require(row.get(key) instanceof Number n && n.toString().matches("[0-9]+"),"Provide nonnegative " + key);
        return Long.parseLong(row.get(key).toString());
    }
}
