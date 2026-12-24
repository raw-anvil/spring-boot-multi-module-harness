package harness;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class Layout {
    private static final String BASE = "com.rawanvil.harness";
    private static final Map<String, String> LAYERS = Map.of(
            "api", "presentation", "application", "application\\.(command|query)",
            "domain", "domain", "storage-db", "infra");
    static void verify(File file, String name, String pkg, CompilationUnitTree unit, List<String> failures) {
        var module = file.toString().split("/src/main/")[0];
        var role = new File(module).getName().substring("spring-harness-".length());
        if (role.equals("api") && pkg.equals(BASE)
                && Set.of("Application", "ClockConfiguration", "ApiExceptionHandler").contains(name)) return;
        var business = "(?![a-z]+(?:query|command|domain|infra|presentation)\\.)[a-z][a-z0-9]*";
        var extension = ExtensionLayout.PACKAGES.get(role);
        var layer = extension == null ? LAYERS.get(role) : Pattern.quote(extension);
        if (!pkg.matches(Pattern.quote(BASE) + "\\." + business + "\\." + layer))
            failures.add(file + ": " + "Use " + BASE + ".<feature>." + (extension == null ? layer : extension));
        if (name.endsWith("UseCase") && !role.equals("application")) failures.add(file + ": " + "Move UseCase into application.");
        if (name.endsWith("Controller") && !role.equals("api")) failures.add(file + ": " + "Move Controller into presentation.");
        if (name.endsWith("Entity") && !role.equals("storage-db")) failures.add(file + ": " + "Move Entity into infra.");
        if (name.endsWith("UseCase") || role.equals("domain") && !name.endsWith("Id") && !name.endsWith("Exception")) {
            var test = new File(module + "/src/test/java/" + pkg.replace('.', '/') + "/" + name + "Test.java");
            if (unit.getTypeDecls().getFirst().getKind() != Tree.Kind.INTERFACE && !hasTest(test, name))
                failures.add(file + ": " + "Add " + name + "Test.java");
        }
    }

    private static boolean hasTest(File file, String name) {
        if (!file.isFile()) return false;
        try {
            var source = Files.readString(file.toPath());
            return source.matches("(?s).*\\bclass\\s+" + name + "Test\\b.*")
                    && source.matches("(?s).*@([a-z.]+\\.)?(Test|ParameterizedTest|RepeatedTest|TestFactory)\\b.*");
        } catch (IOException error) {
            throw new IllegalStateException("Cannot check test: " + file, error);
        }
    }
}
