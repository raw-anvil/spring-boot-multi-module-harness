package harness.ops;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import static harness.ops.Workspace.*;

public final class ExampleProof {
    public static void run(Workspace source) throws Exception {
        source.temporary(true, w -> {
            Extensions.install(w);
            var test = PACKAGE + ".ticket.TicketOutboxIntegrationTest";
            var method = "completionLinksOnlyTheClaimedJob";
            var args = List.of("./gradlew", ":" + API + ":integrationTest", "--tests", test + "." + method,
                    "--console=plain", "--max-workers=2");
            var report = API + "/build/test-results/integrationTest/TEST-" + test + ".xml";
            var baseline = w.run(args, Map.of(), "");
            require(baseline.code() == 0 && w.read(report).contains(method + "()"), baseline.output());
            var path = PROJECT + "-messaging/src/main/java/" + BASE + "/ticket/infra/TicketJdbcQueue.java";
            var original = w.read(path);
            var mutant = original.replace("SELECT job_id, ticket, draft", "SELECT job_id, 'second', draft");
            require(!original.equals(mutant), "Update the example mutation to match the INSERT.");
            w.write(path, mutant);
            Files.delete(w.path(report));
            var result = w.run(args, Map.of(), "");
            require(result.code() != 0 && Files.isRegularFile(w.path(report))
                    && w.read(report).contains(method + "()")
                    && w.read(report).contains("org.opentest4j.AssertionFailedError")
                    && w.read(report).contains("expected: &lt;1&gt; but was: &lt;0&gt;"), result.output());
            System.out.println("Example passed on clean data and rejected an outbox linked to the wrong ticket.");
        });
    }
}
