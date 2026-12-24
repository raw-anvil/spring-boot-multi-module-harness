package harness.ops;

import groovy.json.JsonSlurper;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import static harness.ops.Workspace.*;

public final class Agent {
    private static final Pattern DOMAIN = Pattern.compile(Pattern.quote(PROJECT+"-domain/src/main/java/"+BASE+"/")
            + "([a-z][a-z0-9]*)/.*\\.java");
    private final Workspace workspace;
    private final Catalog catalog;
    private final List<String> warnings = new ArrayList<>();
    private final StringBuffer output = new StringBuffer();
    private String task = "fastCheck";
    private boolean includeExample;
    private String base = "";
    private String head = "";

    public Agent(Workspace w, boolean stop) throws Exception {
        workspace = w;
        if (stop) {
            var input = (Map<?,?>) new JsonSlurper().parse(System.in);
            var files = Boolean.TRUE.equals(input.get("stop_hook_active")) ? Set.<String>of() : pending(w);
            if (files.isEmpty()) task = "";
            else if (files.stream().allMatch(name -> name.toLowerCase(Locale.ROOT).endsWith(".md"))) task="docsCheck";
            includeExample = files.stream().anyMatch(file -> file.startsWith("example/"));
            if (includeExample && files.stream().allMatch(file -> file.startsWith("example/"))) {
                task = "exampleFastCheck";
            }
            warnings.addAll(reminders(w,files));
        }
        boolean head = !task.isEmpty() && Files.exists(w.path(".git")) &&
                w.run(List.of("git","rev-parse","--verify","HEAD"), Map.of(),"").code()==0;
        catalog = task.isEmpty() ? null : new Catalog(w,head ? (base.isEmpty() ? "HEAD" : base) : "");
    }

    private Set<String> pending(Workspace w) throws Exception {
        var files = new TreeSet<>(changed(w,""));
        var current = w.run(List.of("git","rev-parse","--verify","HEAD"),Map.of(),"");
        if (current.code()!=0) return files;
        head = current.output().strip();
        String marker = ".gradle/harness/verified-head";
        if (Files.isRegularFile(w.path(marker))) {
            var saved = w.read(marker).strip();
            if (saved.matches("[0-9a-f]{40}") && w.run(List.of("git","cat-file","-e",saved),Map.of(),"").code()==0)
                base = saved;
        }
        if (base.isEmpty()) {
            var merge = w.run(List.of("git","merge-base","HEAD","origin/main"),Map.of(),"");
            base = merge.code()==0 ? merge.output().strip() :
                    w.exec("git","rev-list","--first-parent","--max-parents=0","HEAD").strip();
        }
        if (!base.equals(head)) files.addAll(changed(w,base));
        return files;
    }

    public boolean includeExample() { return includeExample && !task.equals("exampleFastCheck"); }
    public String task() { return task; }
    public void capture(CharSequence text) { output.append(text); }
    private boolean checksCompleted;
    public boolean warned() {
        checksCompleted = true;
        return !warnings.isEmpty();
    }

    static Set<String> changed(Workspace w, String base) throws Exception {
        require(base.isEmpty() || base.matches("[a-f0-9]{40}"),"Expected full base SHA");
        var changes = base.isEmpty() ? w.exec("git","status","--porcelain=v1","-z","-uall","--no-renames")
                : w.exec("git","diff","--name-only","--no-renames","-z",base,"HEAD");
        var paths = new TreeSet<String>();
        for (var name : changes.split("\0")) if (!name.isEmpty()) paths.add(name.substring(base.isEmpty()?3:0));
        return paths;
    }

    static Set<String> reminders(Workspace w, Set<String> paths) {
        var messages = new TreeSet<String>();
        for (var path : paths) {
            var match = DOMAIN.matcher(path);
            if (!match.matches()) continue;
            String doc = "docs/domain/" + match.group(1) + ".md";
            if (!paths.contains(doc) || !Files.isRegularFile(w.path(doc)))
                messages.add("업무 규칙이 바뀌었으면 " + doc + "를 고치고, 아니면 고치지 않은 이유를 답변에 적으세요.");
        }
        return messages;
    }

    public static void ci(Workspace w, String base) throws Exception {
        new Catalog(w,base);
        var paths = changed(w,base);
        Policy.report(w,base,paths);
        for (var message : reminders(w,paths)) System.out.println("::warning::" + message);
    }

    record Issue(String id, String check, String detail, String fix, Set<String> related) {
        Issue(String id, String check, String detail, String fix) {
            this(id,check,detail,fix,new LinkedHashSet<>());
        }
        Map<String,Object> data() {
            return Map.of("id",id,"check",check,"detail",detail,"fix",fix,"related",related);
        }
    }

    static List<Issue> diagnose(String text, Catalog catalog, String task) {
        var found = new LinkedHashMap<String,Issue>();
        for (var line : text.lines().toList()) {
            if (line.contains("missing local file:") || line.contains("invalid local path:")
                    || line.contains("missing Java declaration:")) {
                found.put(line,new Issue("DOC-001","docsCheck",line.strip(),"문서 링크 또는 관련 코드의 선언 이름을 수정하세요."));
                continue;
            }
            for (var rule : catalog.rules.values()) {
                if (rule.label().equals("ref") && !line.contains("injected Clock")) continue;
                if (rule.check().equals("Stop") || !line.contains(rule.diagnostic())) continue;
                var issue = found.computeIfAbsent(line+"\0"+rule.fix(), k -> new Issue(rule.id(),rule.check(),
                        line.substring(0,Math.min(500,line.length())).strip(),rule.fix()));
                if (!issue.id.equals(rule.id())) issue.related.add(rule.id());
            }
        }
        if (found.isEmpty()) return List.of(new Issue("HARNESS-001",task,
                text.substring(Math.max(0,text.length()-1600)),"첫 실패 작업과 원인 로그를 확인한 뒤 다시 실행하세요."));
        return List.copyOf(found.values());
    }

    public void finish(Throwable failure) throws Exception {
        if (task.isEmpty()) return;
        boolean passed = failure == null || checksCompleted;
        for (var cause=failure; cause!=null; cause=cause.getCause()) output.append("\n").append(cause.getMessage());
        var issues = passed ? List.<Issue>of() : diagnose(output.toString(),catalog,task);
        workspace.report("check",Map.of("task",task,"passed",passed,"warnings",warnings,
                "issues",issues.stream().map(Issue::data).toList()));
        if (failure == null && !head.isEmpty() && changed(workspace,"").isEmpty()
                && workspace.exec("git","rev-parse","HEAD").strip().equals(head))
            workspace.write(".gradle/harness/verified-head",head);
        issues.stream().limit(8).forEach(i -> System.err.println("["+i.id+"] "+i.detail+"\n"+i.fix));
        warnings.forEach(System.err::println);
    }
}
