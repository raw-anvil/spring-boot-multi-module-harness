package harness.ops;

import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.util.*;
import static harness.ops.Workspace.*;

final class Policy {
    static void report(Workspace w, String base, Set<String> paths) throws Exception {
        var protectedPaths = paths.stream().filter(p -> p.matches(
                "(build-logic/|config/|[.]github/|[.]claude/|[.]codex/|gradle/).*|.*(ArchitectureTest.java|[.]gradle.kts)"))
                .toList();
        var report = new StringBuilder("### Harness policy review\n\n");
        var before = new HashSet<String>();
        if (!w.exec("git","ls-tree",base,"--",Catalog.FILE).isBlank())
            before.addAll(Catalog.parse(w.exec("git","show",base+":"+Catalog.FILE)).keySet());
        var after = Catalog.parse(w.read(Catalog.FILE)).keySet();
        var added = new TreeSet<>(after);
        added.removeAll(before);
        before.removeAll(after);
        report.append("Added IDs ").append(added.size()).append(" · Removed IDs ").append(before.size())
                .append(" · Review files ").append(protectedPaths.size()).append("\n\n");
        var diff = w.exec("git","diff","--unified=0",base,"HEAD","--","config/checkstyle","config/pmd.xml",
                "build-logic/src/main/kotlin/harness.java.gradle.kts");
        report.append("Changed threshold lines (review old and new values)\n\n");
        for (var line : diff.lines().toList()) {
            if (!line.matches("^[+-].*(max|limit|reportLevel|problemDepth).*")) continue;
            report.append("    ").append(line.replaceAll("[^a-zA-Z0-9 +_=.-]"," ")).append("\n");
        }
        report.append("\n");
        for (var path : protectedPaths) {
            var kind = path.startsWith("config/regression/") ? "Regression" :
                    path.startsWith(".github/") ? "CI" : "Policy";
            report.append("- ").append(kind).append(" ").append(path.replaceAll("[^a-zA-Z0-9._/-]","_")).append("\n");
        }
        var text = report.toString();
        w.write("build/reports/harness/policy.md",text);
        System.out.print(text);
        var summary = System.getenv("GITHUB_STEP_SUMMARY");
        if (summary != null) Files.writeString(Path.of(summary),text,StandardOpenOption.APPEND);
    }
}
