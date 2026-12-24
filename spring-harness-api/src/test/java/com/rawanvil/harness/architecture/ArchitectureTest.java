package com.rawanvil.harness.architecture;

import static com.tngtech.archunit.core.domain.JavaModifier.PUBLIC;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
    private static final String ROOT = "com.rawanvil.harness";
    private static final String VERBS = "Register|Create|Update|Delete|Get|Find|List|Search|Cancel|Activate|Deactivate";
    private static final Set<String> RELATIONS = Set.of("ManyToOne", "OneToMany", "OneToOne", "ManyToMany");
    private static final Set<String> INJECT = Set.of("Autowired", "Inject", "Resource", "Value", "PersistenceContext");

    @Test
    void enforceBoundaries() {
        var types = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
        verify(types);
    }

    void verify(com.tngtech.archunit.core.domain.JavaClasses types) {
        assertTrue(types.contain(ROOT + ".Application"), "Check classpath: Application");
        if (types.size() == 1) {
            types.forEach(this::inspect);
            return;
        }
        var layers = Set.of(".presentation", ".application.command", ".application.query", ".domain", ".infra");
        for (String layer : layers) {
            assertTrue(types.stream().anyMatch(t -> t.getPackageName().endsWith(layer)), "Check classpath: " + layer);
        }
        noClasses().that().resideInAPackage("..domain..").should().dependOnClassesThat()
                .resideInAnyPackage("..application..", "org.springframework..", "jakarta.persistence..", "..infra..")
                .because("keep the domain independent").check(types);
        noClasses().that().resideInAPackage("..application..").should().dependOnClassesThat()
                .resideInAnyPackage("..infra..", "..presentation..").because("inject a port").check(types);
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(types);
        types.forEach(this::inspect);
    }

    private void inspect(JavaClass type) {
        var name = type.getSimpleName();
        assertFalse(name.matches(".*(Manager|Helper|Util|Common|Processor)"), "Name the responsibility: " + name);
        if (name.endsWith("UseCase")) {
            assertTrue(name.matches("(" + VERBS + ")[A-Z].*UseCase"), "Use verb + subject + UseCase: " + name);
            assertEquals(1, type.getMethods().stream().filter(m -> m.getModifiers().contains(PUBLIC)).count(),
                    "Expose one UseCase method: " + name);
        }
        type.getDirectDependenciesFromSelf().forEach(this::dependency);
        type.getMethodReferencesFromSelf().forEach(ref -> checkReference(type, ref.getTargetOwner()));
        type.getMethodCallsFromSelf().forEach(this::call);
        type.getMethods().forEach(this::method);
        type.getFields().forEach(field -> field.getAnnotations().forEach(a ->
                injection(a.getRawType().getSimpleName(), field.getFullName())));
        type.getFields().forEach(field -> assertFalse(field.getRawType().getName().startsWith("java.util.Optional"),
                "Return Optional instead of storing it: " + field.getFullName()));
        type.getFieldAccessesFromSelf().forEach(access -> assertFalse(
                access.getTarget().getFullName().equals("java.lang.System.out"), "Use SLF4J: " + access));
        type.getConstructors().forEach(c -> assertTrue(!injected(type) || c.getRawParameterTypes().size() <= 4,
                "Split injected responsibilities: " + c.getFullName()));
    }

    private void checkReference(JavaClass from, JavaClass to) {
        if (to.getName().endsWith("UseCase") && from.getName().endsWith("UseCase")) {
            assertFalse(feature(from).equals(feature(to)), "Do not delegate to another UseCase via reference");
        }
    }

    private boolean injected(JavaClass type) {
        return type.getAnnotations().stream().anyMatch(a -> a.getRawType().getSimpleName()
                .matches("Component|Service|Repository|RestController|Controller|Configuration|Named"));
    }

    private void injection(String annotation, String target) {
        assertFalse(INJECT.contains(annotation), "Inject through the constructor: " + target);
    }

    private void method(JavaMethod method) {
        var owner = method.getOwner();
        method.getAnnotations().forEach(a -> injection(a.getRawType().getSimpleName(), method.getFullName()));
        checkSetter(method);
        if (owner.isMetaAnnotatedWith("org.springframework.stereotype.Controller")
                || owner.isAnnotatedWith("org.springframework.stereotype.Controller")) {
            checkEndpoint(owner);

            checkController(method);
        }
    }

    private void checkEndpoint(JavaClass owner) {
        assertTrue(owner.getSimpleName().endsWith("Controller"), "Name HTTP endpoints Controller");
        assertTrue(owner.getPackageName().endsWith(".presentation"), "Move HTTP endpoints to presentation");
        var profile = owner.getAnnotationOfType(org.springframework.context.annotation.Profile.class);
        assertEquals(java.util.List.of("local"), java.util.List.of(profile.value()), "Require local profile");
    }

    private void checkSetter(JavaMethod method) {
        if (method.getOwner().getPackageName().endsWith(".domain")) {
            forbidSetter(method);
        }
        if (method.getOwner().isAnnotatedWith("jakarta.persistence.Entity")) {
            forbidSetter(method);
        }
    }

    private void forbidSetter(JavaMethod method) {
        assertFalse(method.getModifiers().contains(PUBLIC) && method.getName().matches("set[A-Z].*"),
                "Use a named state transition: " + method);
    }

    private void checkController(JavaMethod method) {
        var calls = method.getMethodCallsFromSelf();
        assertEquals(1, calls.stream().filter(c -> c.getTargetOwner().getName().endsWith("UseCase")).count(),
                "Call one UseCase: " + method);
    }

    private void dependency(Dependency dependency) {
        var to = dependency.getTargetClass();
        var target = to.getPackageName();
        assertFalse(target.equals("jakarta.persistence") && RELATIONS.contains(to.getSimpleName()),
                "Map the foreign ID instead: " + dependency);
        if (!target.startsWith(ROOT + ".")) {
            return;
        }
        checkQuery(dependency);
        checkLayers(dependency);
        checkPresentation(dependency);
    }

    private void checkQuery(Dependency dependency) {
        var to = dependency.getTargetClass();
        if (dependency.getOriginClass().getPackageName().endsWith(".query")) {
            assertFalse(to.getName().endsWith("Repository"), "Query must use a Reader");
        }
    }

    private void checkLayers(Dependency dependency) {
        var from = dependency.getOriginClass();
        var to = dependency.getTargetClass();
        var source = from.getPackageName();
        var target = to.getPackageName();
        assertFalse(target.endsWith(".domain") && !feature(from).equals(feature(to)),
                "Use the other feature's application: " + dependency);
        var ends = Set.of("command:query", "query:command");
        var pair = source.substring(source.lastIndexOf('.') + 1) + ":" + target.substring(target.lastIndexOf('.') + 1);
        assertFalse(ends.contains(pair), "Split CQRS: " + dependency);
    }

    private void checkPresentation(Dependency dependency) {
        var source = dependency.getOriginClass().getPackageName();
        var to = dependency.getTargetClass();
        var target = to.getPackageName();
        if (source.endsWith(".presentation")) {
            assertTrue(target.endsWith(".presentation") || target.contains(".application."),
                    "Call a UseCase instead: " + dependency);
            assertFalse(to.getName().matches(".*(Reader|Repository|Adapter|Service)"), "Use a UseCase: " + dependency);
        }
    }

    private String feature(JavaClass type) {
        return type.getPackageName().substring(ROOT.length()).replaceFirst("^\\.", "").split("\\.")[0];
    }

    private void call(JavaMethodCall call) {
        if (call.getTargetOwner().getName().equals("java.time.Clock")) {
            checkClock(call);
        }
        checkUseCases(call);
        checkTransport(call);
        checkTime(call);
    }

    private void checkTime(JavaMethodCall call) {
        var target = call.getTarget();
        if (target.getName().equals("now") && target.getRawParameterTypes().isEmpty()) {
            throw new AssertionError("Clock을 주입받아 쓰세요. " + call);
        }
    }

    private void checkClock(JavaMethodCall call) {
        if (call.getTarget().getName().startsWith("system")) {
            assertEquals(ROOT + ".Application", call.getOriginOwner().getName(), "Inject Clock");
        }
    }

    private void checkUseCases(JavaMethodCall call) {
        var from = call.getOriginOwner();
        var to = call.getTargetOwner();
        if (from.getName().endsWith("UseCase") && to.getName().endsWith("UseCase")) {
            assertFalse(feature(from).equals(feature(to)), "Move shared logic into the domain: " + call);
        }
    }

    private void checkTransport(JavaMethodCall call) {
        var from = call.getOriginOwner();
        var to = call.getTargetOwner();
        if (from.getName().endsWith("Controller") && to.getPackageName().startsWith(ROOT + ".")) {
            assertTrue(to.getName().matches(".*(UseCase|Request|Response|View|Command|Query)"),
                    "Use only request/response mapping and UseCases: " + call);
        }
    }
}
