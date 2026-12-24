package com.rawanvil.harness.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

class ArchitectureProbe {
    @Test
    void isolatedMutations() throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        try (var manager = compiler.getStandardFileManager(null, null, null);
                var cases = Files.list(Path.of("regression/arch"))) {
            for (var dir : cases.sorted().toList()) {
                var output = Files.createDirectory(dir.resolve("classes"));
                try (var files = Files.walk(dir.resolve("src"))) {
                    var units = manager.getJavaFileObjectsFromPaths(files.filter(Files::isRegularFile).toList());
                    var options = List.of("-classpath", System.getProperty("fixtureClasspath"), "-proc:none", "-d", output.toString());
                    if (!compiler.getTask(null, manager, null, options, null, units).call()) {
                        throw new AssertionError("Invalid fixture " + dir);
                    }
                }
                var classes = new ClassFileImporter().importPath(output);
                if (!classes.contain("com.rawanvil.harness.partner.infra.PartnerJpaReader")
                        || !classes.contain("com.rawanvil.harness.partner.infra.PartnerJpaRepository")) {
                    throw new AssertionError("Missing infrastructure implementations");
                }
                try {
                    new ArchitectureTest().verify(classes);
                } catch (AssertionError error) {
                    if (!error.getMessage().contains(Files.readString(dir.resolve("expected")))) throw error;
                    Files.createFile(dir.resolve("passed"));
                    continue;
                }
                throw new AssertionError("Missed mutation " + dir);
            }
        }
    }
}
