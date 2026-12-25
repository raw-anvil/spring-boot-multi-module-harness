package harness.ops;

import harness.IntegrationProof;
import harness.SourceRules;
import java.io.File;
import java.nio.file.Files;
import java.util.Set;
import javax.tools.ToolProvider;
import static harness.ops.Workspace.require;

final class IntegrationContracts {
    static void run(Workspace source) throws Exception {
        expect("full integrationTest", () -> IntegrationProof.verify(false, false, Set.of(), Set.of()));
        expect("full integrationTest", () -> IntegrationProof.verify(true, true, Set.of(), Set.of()));
        expect("MySQL", () -> IntegrationProof.verify(true, false, Set.of(new File("h2-2.3.jar")), Set.of()));
        source.temporary(false, w -> {
            var dir = w.path("probe");
            var src = "probe/src/integrationTest/java/fixture/";
            w.write(src + "Mock.java", annotation("org.mockito", "Mock"));
            w.write(src + "Transactional.java", annotation("org.springframework.transaction.annotation", "Transactional"));
            w.write(src + "Mockito.java", "package org.mockito; public class Mockito { public static <T> T mock(Class<T> type) { return null; } }");
            var path = src + "Fixture.java";
            w.write(path, w.read("config/regression/fixtures/integration-proof.txt"));
            expect("assertThrows", () -> SourceRules.verify(Set.of(w.path(path).toFile())));
            int code = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-proc:none", "-d", dir.toString(),
                    w.path(path).toString(), w.path(src + "Mockito.java").toString(), w.path(src + "Mock.java").toString(), w.path(src + "Transactional.java").toString());
            require(code == 0, "Compile integration guard fixtures");
            for (var entry : java.util.Map.of("Direct", "real storage", "Store", "real storage", "Http", "test transactions", "Embedded", "MySQL").entrySet()) {
                var folder = Files.createDirectory(dir.resolve(entry.getKey()));
                var file = entry.getKey() + ".class";
                Files.move(dir.resolve("fixture").resolve(file), folder.resolve(file));
                expect(entry.getValue(), () -> IntegrationProof.verify(true, false, Set.of(), Set.of(folder.toFile())));
                Files.delete(folder.resolve(file));
            }
            IntegrationProof.verify(true, false, Set.of(), Set.of(dir.toFile()));
        });
        System.out.println("Integration proof contracts passed");
    }

    private static String annotation(String pkg, String name) {
        return "package " + pkg + "; @java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.RUNTIME) public @interface " + name + " {}";
    }

    private static void expect(String message, HarnessTest.RunnableCheck check) throws Exception {
        try { check.run(); }
        catch (IllegalStateException failure) {
            require(failure.getMessage().contains(message), failure.getMessage());
            return;
        }
        throw new AssertionError("Missing integration diagnostic: " + message);
    }
}
