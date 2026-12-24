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
    private static final Set<String> TECHNOLOGIES = Set.of("Jpa", "Http", "Memory", "Jdbc");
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
        if (types.stream().allMatch(t -> Set.of(ROOT + ".Application", ROOT + ".Application$Exchange")
                .contains(t.getName()))) {
            types.forEach(this::inspect);
            return;
        }
        verifyExampleLayers(types);
        verifyDependencies(types);
        types.forEach(this::inspect);
        relationships(types);
    }

    private void verifyExampleLayers(com.tngtech.archunit.core.domain.JavaClasses types) {
        if (getClass().getResource("/harness-example.marker") == null) {
            return;
        }
        var layers = Set.of(".presentation", ".application.command", ".application.query", ".domain", ".infra");
        for (String layer : layers) {
            assertTrue(types.stream().anyMatch(t -> t.getPackageName().endsWith(layer)), "Check classpath: " + layer);
        }
    }

    private void verifyDependencies(com.tngtech.archunit.core.domain.JavaClasses types) {
        noClasses().that().resideInAPackage("..domain..").should().dependOnClassesThat()
                .resideInAnyPackage("..application..", "org.springframework..", "jakarta.persistence..", "..infra..")
                .because("keep the domain independent").allowEmptyShould(true).check(types);
        noClasses().that().resideInAPackage("..application..").should().dependOnClassesThat()
                .resideInAnyPackage("..infra..", "..presentation..").because("inject a port")
                .allowEmptyShould(true).check(types);
        slices().matching(ROOT + ".(*)..").should().beFreeOfCycles().check(types);
    }

    private void inspect(JavaClass type) {
        var name = type.getSimpleName();
        assertFalse(name.matches(".*(Manager|Helper|Util|Common|Processor)"), "Name the responsibility: " + name);
        if (name.endsWith("UseCase")) {
            checkAction(type);
            assertEquals(1, type.getMethods().stream().filter(m -> m.getModifiers().contains(PUBLIC)).count(),
                    "Expose one UseCase method: " + name);
        }
        type.getDirectDependenciesFromSelf().forEach(this::dependency);
        type.getMethodReferencesFromSelf().forEach(this::checkReference);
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

    private void relationships(com.tngtech.archunit.core.domain.JavaClasses types) {
        var actions = types.stream().filter(type -> type.getPackageName().contains(".application."))
                .filter(type -> type.getSimpleName().endsWith("UseCase"))
                .map(this::actionKey).collect(java.util.stream.Collectors.toSet());
        types.forEach(type -> checkRelationship(type, actions));
    }

    private String actionKey(JavaClass type) {
        return feature(type) + "." + stem(type);
    }

    private void checkRelationship(JavaClass type, Set<String> actions) {
        var name = type.getSimpleName();
        if (type.getPackageName().endsWith(".domain")) {
            return;
        }
        if (name.matches(".*(Command|Query|Request)")) {
            assertTrue(actions.contains(actionKey(type)), "Missing same-feature UseCase for " + type);
        }
        checkData(type, actions);
        checkImplementation(type);
        checkEntry(type);
    }

    private void checkData(JavaClass type, Set<String> actions) {
        if (type.getSimpleName().matches(".*(View|Response)")) {
            assertFalse(actions.contains(actionKey(type)), "Data name matches an action: " + type);
        }
    }

    private void checkImplementation(JavaClass type) {
        if (!(type.getPackageName() + ".").contains(".infra.")) {
            return;
        }
        var ports = type.getAllRawInterfaces().stream().filter(this::isPort).toList();
        if (type.getSimpleName().matches(".*(Reader|Repository|Notifier|Client|Queue)")) {
            assertFalse(ports.isEmpty(), "Implement an application or domain port: " + type);
        }
        ports.forEach(port -> checkTechnology(type, port));
    }

    private boolean isPort(JavaClass type) {
        return type.getPackageName().startsWith(ROOT + ".")
                && type.getPackageName().matches(".+[.](application[.](command|query)|domain)");
    }

    private void checkTechnology(JavaClass type, JavaClass port) {
        var name = port.getSimpleName();
        var subject = name.replaceFirst("(Reader|Repository|Notifier|Client|Queue)$", "");
        var role = name.substring(subject.length());
        assertFalse(role.isEmpty(), "Identify the interface role: " + port);
        assertEquals(feature(port), feature(type), "Implement ports in their own feature");
        assertTrue(TECHNOLOGIES.stream().anyMatch(tech -> type.getSimpleName().equals(subject + tech + role)),
                "Insert technology before the port role: " + type + " implements " + port);
    }

    private void checkEntry(JavaClass type) {
        if (!type.getPackageName().matches(".+[.](batch|worker)")) {
            return;
        }
        type.getDirectDependenciesFromSelf().stream().map(Dependency::getTargetClass)
                .filter(target -> target.getPackageName().startsWith(ROOT + "."))
                .filter(target -> !target.equals(type)).forEach(this::entryTarget);
        assertFalse(type.getMethods().isEmpty(), "Entry requires one UseCase: " + type);
        type.getMethods().forEach(method -> checkCalls(method, "Entry requires one UseCase: "));
    }

    private void entryTarget(JavaClass target) {
        assertTrue(target.getPackageName().matches(".+[.]application[.](command|query)"),
                "Batch and Worker must use application inputs and UseCases: " + target);
        assertTrue(target.isRecord() || target.getSimpleName().matches(".*(UseCase|Command|Query)"),
                "Batch and Worker must use application inputs and UseCases: " + target);
    }

    private void checkAction(JavaClass type) {
        var stem = stem(type);
        var feature = feature(type);
        assertTrue(stem.length() > feature.length() && stem.regionMatches(true, 0, feature, 0, feature.length())
                && Character.isUpperCase(stem.charAt(feature.length())), "Use verb after the subject: " + type);
        type.getMethods().stream().filter(method -> method.getModifiers().contains(PUBLIC))
                .flatMap(method -> method.getRawParameterTypes().stream())
                .filter(input -> input.getSimpleName().matches(".+(Command|Query)"))
                .forEach(input -> assertEquals(stem, stem(input), "Match UseCase input: " + type));
    }

    private String stem(JavaClass type) {
        return type.getSimpleName().replaceFirst("(UseCase|Command|Query|Request|View|Response)$", "");
    }

    private void checkReference(com.tngtech.archunit.core.domain.JavaMethodReference ref) {
        var from = ref.getOriginOwner();
        var to = ref.getTargetOwner();
        if (to.getName().endsWith("UseCase") && from.getName().endsWith("UseCase")) {
            assertFalse(illegalDelegation(from, to,
                    ref.getTarget().resolveMember().map(this::isPrivate).orElse(false)),
                    "Do not delegate to another UseCase via reference");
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

            checkCalls(method, "Call one UseCase: ");
        }
    }

    private void checkEndpoint(JavaClass owner) {
        assertTrue(owner.getSimpleName().endsWith("Controller"), "Name HTTP endpoints Controller");
        assertTrue(owner.getPackageName().endsWith(".presentation"), "Move HTTP endpoints to presentation");
        if (getClass().getResource("/harness-example.marker") == null) {
            return;
        }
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

    private void checkCalls(JavaMethod method, String message) {
        var calls = method.getMethodCallsFromSelf().stream().map(JavaMethodCall::getTargetOwner)
                .filter(type -> type.getSimpleName().endsWith("UseCase")).toList();
        assertEquals(1, calls.size(), message + method);
        method.getRawParameterTypes().stream().filter(type -> type.getSimpleName().endsWith("Request"))
                .forEach(request -> assertEquals(stem(calls.getFirst()), stem(request), "Match Request: " + method));
    }

    private void dependency(Dependency dependency) {
        var to = dependency.getTargetClass();
        var target = to.getPackageName();
        assertFalse(target.equals("jakarta.persistence") && RELATIONS.contains(to.getSimpleName()),
                "Map the foreign ID instead: " + dependency);
        rejectDirectIO(dependency, target);
        if (!target.startsWith(ROOT + ".")) {
            return;
        }
        checkQuery(dependency);
        checkLayers(dependency);
        checkPresentation(dependency);
    }

    private boolean protectedLayer(String origin) {
        return origin.matches(".+[.](presentation|command|query|worker|batch|domain)");
    }

    private void rejectDirectIO(Dependency dependency, String target) {
        var origin = dependency.getOriginClass().getPackageName();
        if (!protectedLayer(origin)) {
            return;
        }
        assertFalse(dependency.getTargetClass().getName().matches(
                "java[.]net[.](.*URLConnection|.*Socket)|java[.]nio[.]channels[.].*SocketChannel"),
                "Move direct I/O behind an infra port: " + dependency);
        var blocked = Set.of("java.sql", "javax.sql", "java.net.http", "org.springframework.jdbc",
                "org.springframework.web.client", "org.springframework.web.reactive.function.client",
                "org.springframework.data", "org.springframework.orm", "org.springframework.kafka",
                "org.springframework.amqp", "org.springframework.ai", "org.apache.kafka", "org.hibernate",
                "jakarta.persistence", "okhttp3", "org.apache.hc", "com.openai", "software.amazon.awssdk");
        assertFalse(blocked.stream().anyMatch(p -> target.equals(p) || target.startsWith(p + ".")),
                "Move direct I/O behind an infra port: " + dependency);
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
            assertFalse(to.getName().matches(".*(Reader|Repository|Client|Notifier|Queue|Adapter|Service)"),
                    "Use a UseCase: " + dependency);
        }
    }

    private String feature(JavaClass type) {
        return type.getPackageName().substring(ROOT.length()).replaceFirst("^\\.", "").split("\\.")[0];
    }

    private void call(JavaMethodCall call) {
        if (call.getTargetOwner().getName().equals("java.time.Clock")) {
            checkClock(call);
        }
        checkUrl(call);
        checkUseCases(call);
        checkTransport(call);
        checkTime(call);
    }

    private void checkUrl(JavaMethodCall call) {
        if (protectedLayer(call.getOriginOwner().getPackageName())
                && call.getTargetOwner().getName().equals("java.net.URL")) {
            assertFalse(Set.of("openConnection", "openStream", "getContent").contains(call.getTarget().getName()),
                    "Move direct I/O behind an infra port: " + call);
        }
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
            assertFalse(illegalDelegation(from, to,
                    call.getTarget().resolveMember().map(this::isPrivate).orElse(false)),
                    "Move shared logic into the domain: " + call);
        }
    }

    private boolean isPrivate(JavaMethod method) {
        return method.getModifiers().contains(com.tngtech.archunit.core.domain.JavaModifier.PRIVATE);
    }

    private boolean illegalDelegation(JavaClass from, JavaClass to, boolean privateMethod) {
        if (from.equals(to)) {
            return !privateMethod;
        }
        return feature(from).equals(feature(to));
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
