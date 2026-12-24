package harness.ops;

import java.nio.file.*;
import java.util.*;
import static harness.ops.Workspace.*;

final class HookTest {
    private static final String REPORT = "build/reports/harness/check.json";
    private static final String DOMAIN = PROJECT+"-domain/src/main/java/"+BASE+"/";
    private static final String DOC = "docs/domain/partner.md";
    private final Workspace w;
    private final String command;
    private final Map<String,String> env;

    HookTest(Workspace w, String agent) throws Exception {
        this.w=w;
        boolean claude = agent.equals("claude");
        var config = (Map<?,?>) w.json(claude ? ".claude/settings.json" : ".codex/hooks.json");
        var hooks = (Map<?,?>) config.get("hooks");
        var stop = (Map<?,?>) ((List<?>) hooks.get("Stop")).getFirst();
        var hook = (Map<?,?>) ((List<?>) stop.get("hooks")).getFirst();
        require("command".equals(hook.get("type")) && Integer.valueOf(300).equals(hook.get("timeout")), "Check Stop settings");
        command = hook.get("command").toString();
        env = Map.of("CLAUDE_PROJECT_DIR",claude ? w.root().toString() : "");
    }

    private String stop(int code, boolean retry) throws Exception {
        var result = new Workspace(w.path("docs")).run(List.of("bash","-c",command),env,
                "{\"hook_event_name\":\"Stop\",\"stop_hook_active\":"+retry+"}");
        require(result.code()==code,"Expected hook exit "+code+" but got "+result.code()+"\n"+result.output());
        return result.output();
    }

    private void report(String task, boolean pass) throws Exception {
        var data = (Map<?,?>) w.json(REPORT);
        require(task.equals(data.get("task")) && Boolean.valueOf(pass).equals(data.get("passed")), data.toString());
    }

    void verify() throws Exception {
        HarnessTest.commit(w);
        String boundary = PROJECT+"-storage-db/src/main/java/"+BASE+"/partner/infra/PartnerBoundaryEntity.java";
        String valid = w.read(Catalog.DIRECTORY+"fixtures/PartnerBoundaryEntity.java");
        w.write(boundary,valid);
        stop(0,false);
        report("fastCheck",true);
        w.write(boundary,valid+"// TODO\n");
        require(stop(2,false).contains("WHY:"),"Expected comment diagnostic");
        report("fastCheck",false);
        Files.delete(w.path(REPORT));
        stop(0,true);
        require(Files.notExists(w.path(REPORT)),"Stop loop");
        Files.delete(w.path(boundary));
        stop(0,false);
        require(Files.notExists(w.path(REPORT)),"Clean Stop must skip");
        documents();
        var original = w.read(DOC);
        w.write(DOC,original+"\n## 관련 코드\n\nPartnerMissing.execute\n\n\u0060TicketQueue\u0060\n");
        HarnessTest.commit(w);
        var output = stop(2,false);
        require(output.contains("PartnerMissing.execute") && output.contains("TicketQueue"),output);
        w.write(DOC,original+"\n");
        HarnessTest.commit(w);
        stop(0,false);
        report("docsCheck",true);
        Files.delete(w.path(REPORT));
        stop(0,false);
        require(Files.notExists(w.path(REPORT)), "Skip verified commit");
        for (String file : List.of("migration.sql","settings.yml","tools.java","build.gradle.kts","rules.tsv","lib.xml")) {
            String old = Files.exists(w.path(file)) ? w.read(file) : null;
            w.write(file,Objects.toString(old,"")+"\n");
            require(Agent.changed(w,"").contains(file), "Missing change " + file);
            if (old == null) Files.delete(w.path(file));
            else w.write(file,old);
        }
    }

    private void documents() throws Exception {
        var guide = w.read("AGENTS.md");
        var page = w.read(DOC);
        w.write("AGENTS.md", guide+"\n[broken](missing.md)\n");
        w.write(DOC,page+"\n관련 코드는 `AbsentType`, `Partner.roundTrip`이다.\n\n[missing](../absent.md#section)\n");
        var errors = stop(2,false);
        report("docsCheck",false);
        for (var token : List.of("AGENTS.md","missing.md",DOC,"../absent.md","AbsentType","Partner.roundTrip"))
            require(errors.contains(token),"Missing " + token + "\n"+errors);
        w.write("AGENTS.md",guide);
        w.write(DOC,page+"\n[ok](../../AGENTS.md#top) [web](https://example.org) `[text](missing)`\n");
        stop(0,false);
        w.write(DOC,page);
        String file = DOMAIN+"partner/domain/Partner.java";
        String code = w.read(file);
        w.write(file,code+"\n");
        once(stop(2,false));
        report("fastCheck",true);
        stop(0,true);
        w.write(file,code+"// FIXME\n");
        w.write("AGENTS.md",guide+"\n[bad](missing-with-code.md)\n");
        String combined = stop(2,false);
        report("fastCheck",false);
        require(combined.contains("missing-with-code.md") && combined.contains("WHY:"),combined);
        once(combined);
        w.write("AGENTS.md",guide);
        w.write(file,code+"\n");
        w.write(DOC,page+"\n");
        stop(0,false);
        w.write(file,code);
        w.write(DOC,page);
    }

    private static void once(String output) {
        var message = "업무 규칙이 바뀌었으면 docs/domain/partner.md를 고치고, 아니면 고치지 않은 이유를 답변에 적으세요.";
        require(output.indexOf(message)>=0 && output.indexOf(message)==output.lastIndexOf(message),output);
    }

    static void changes(Workspace w) throws Exception {
        w.write(DOC,"before");
        var base = HarnessTest.commit(w);
        for (var name : List.of(PROJECT+"-domain/src/test/java/"+BASE+"/partner/domain/OneTest.java",
                API+"/src/main/java/"+BASE+"/partner/presentation/One.java",PROJECT+"-domain/src/main/resources/application.yml"))
            w.write(name,"");
        require(Agent.reminders(w,Agent.changed(w,"")).isEmpty(),"Ignore non-domain changes");
        HarnessTest.commit(w);
        require(Agent.reminders(w,Agent.changed(w,base)).isEmpty(),"Ignore non-domain changes in CI");
        for (var name : List.of("partner/domain/One.java","partner/domain/Two.java","orders/domain/Other.java"))
            w.write(DOMAIN+name,"");
        require(Agent.reminders(w,Agent.changed(w,"")).size()==2,"Check untracked files");
        w.exec("git","add",".");
        require(Agent.reminders(w,Agent.changed(w,"")).size()==2,"Check staged files");
        HarnessTest.commit(w);
        var warnings = Agent.reminders(w,Agent.changed(w,base));
        require(warnings.size()==2 && warnings.toString().contains("orders.md") && warnings.toString().contains(DOC),"CI warnings");
        w.write(DOC,"after");
        HarnessTest.commit(w);
        require(!Agent.reminders(w,Agent.changed(w,base)).toString().contains(DOC),"Updated document");
        Files.delete(w.path(DOC));
        HarnessTest.commit(w);
        require(Agent.reminders(w,Agent.changed(w,base)).toString().contains(DOC),"Deleted document");
    }
}
