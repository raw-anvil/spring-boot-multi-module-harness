package harness;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.Tree;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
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
        else {
            var errors = new ArrayList<String>();
            for (var declaration : unit.getTypeDecls()) {
                if (declaration instanceof ClassTree type) naming(type.getSimpleName().toString(), pkg, type, errors);
            }
            errors.forEach(error -> failures.add(file + ": " + error));
        }
        if (name.endsWith("UseCase") && !role.equals("application")) failures.add(file + ": " + "Move UseCase into application.");
        if (name.endsWith("Controller") && !role.equals("api")) failures.add(file + ": " + "Move Controller into presentation.");
        if (name.endsWith("Entity") && !role.equals("storage-db")) failures.add(file + ": " + "Move Entity into infra.");
        if (name.endsWith("UseCase") || role.equals("domain") && !name.endsWith("Id") && !name.endsWith("Exception")) {
            var test = new File(module + "/src/test/java/" + pkg.replace('.', '/') + "/" + name + "Test.java");
            if (unit.getTypeDecls().getFirst().getKind() != Tree.Kind.INTERFACE && !hasTest(test, name))
                failures.add(file + ": " + "Add " + name + "Test.java");
        }
    }

    private static final Map<String, Set<String>> ROLES = Map.of(
            "presentation", Set.of("Controller", "Request", "Response"),
            "application.command", Set.of("UseCase", "Command", "Client", "Notifier", "Queue"),
            "application.query", Set.of("UseCase", "Query", "Reader", "View", "Client", "Notifier"),
            "infra", Set.of("Entity", "Reader", "Repository", "Client", "Notifier", "Queue"),
            "batch", Set.of("Batch"), "worker", Set.of("Worker"));
    private static final Set<String> ACTIONS = Set.of("UseCase", "Command", "Query", "Request", "Batch", "Worker");
    private static final Set<String> PORTS = Set.of("Reader", "Repository", "Client", "Notifier", "Queue");

    private static void naming(String name, String pkg, ClassTree type, List<String> errors) {
        var parts = pkg.substring(BASE.length() + 1).split("\\.", 2);
        var feature = parts[0];
        var layer = parts[1].startsWith("infra.") ? "infra" : parts[1];
        if (name.endsWith("Adapter") || name.endsWith("Impl")) {
            errors.add("Avoid Adapter and Impl suffixes: " + name);
            return;
        }
        if (layer.equals("domain") && !name.endsWith("Repository")) {
            if (ROLES.values().stream().flatMap(Set::stream).anyMatch(name::endsWith))
                errors.add("Keep role types in their owning layer: " + name);
            return;
        }
        var allowed = layer.equals("domain") ? Set.of("Repository") : ROLES.getOrDefault(layer, Set.of());
        var role = allowed.stream().filter(name::endsWith).findFirst().orElse(null);
        boolean value = type.getKind() == Tree.Kind.RECORD || type.getKind() == Tree.Kind.ENUM;
        boolean unmarked = value && ROLES.values().stream().flatMap(Set::stream).noneMatch(name::endsWith);
        if (unmarked && !layer.equals("worker") && !layer.equals("batch")) {
            if (!startsWithFeature(name, feature)) errors.add("Prefix the value type with " + feature + ": " + name);
            return;
        }
        if (role == null) {
            var suffix = ROLES.values().stream().flatMap(Set::stream).filter(name::endsWith).findFirst();
            var hint = suffix.map(valueRole -> valueRole + " outside its layer. ").orElse("");
            errors.add(hint + "Choose a role for " + layer + " from " + allowed.stream().sorted().toList() + ": " + name);
            return;
        }
        var stem = name.substring(0, name.length() - role.length());
        if (!startsWithFeature(stem, feature)) {
            errors.add("Start the " + role + " name with " + feature + ": " + name);
            return;
        }
        var detail = stem.substring(feature.length());
        if (ACTIONS.contains(role) && detail.isEmpty())
            errors.add("Add an action before " + role + ": " + name);
        if (PORTS.contains(role)) {
            if (layer.equals("infra") && type.getKind() == Tree.Kind.INTERFACE) errors.add("Move the port out of infra: " + name);
            if (!layer.equals("infra") && type.getKind() != Tree.Kind.INTERFACE) errors.add("Declare a port interface: " + name);
        }
    }

    private static boolean startsWithFeature(String stem, String feature) {
        return stem.length() >= feature.length() && Character.isUpperCase(stem.charAt(0))
                && stem.regionMatches(true, 0, feature, 0, feature.length())
                && (stem.length() == feature.length() || Character.isUpperCase(stem.charAt(feature.length())));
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
