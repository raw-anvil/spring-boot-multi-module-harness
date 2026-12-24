package harness;

import java.io.IOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

public final class TestProof {
    private static final Set<String> TESTS = Set.of("Lorg/junit/jupiter/api/Test;",
            "Lorg/junit/jupiter/api/TestFactory;", "Lorg/junit/jupiter/api/RepeatedTest;",
            "Lorg/junit/jupiter/params/ParameterizedTest;");

    public static void verify(Path classes, String name) throws IOException {
        if (!name.endsWith("UseCaseTest") && !name.contains(".domain.")) return;
        var target = name.replace('.', '/').replaceFirst("Test$", "");
        var model = ClassFile.of().parse(classes.resolve(target + "Test.class"));
        var methods = new HashMap<String,MethodModel>();
        var pending = new ArrayDeque<String>();
        for (var method : model.methods()) {
            var key = method.methodName().stringValue() + method.methodType().stringValue();
            methods.put(key,method);
            if (method.findAttribute(Attributes.runtimeVisibleAnnotations()).stream()
                    .flatMap(a -> a.annotations().stream()).anyMatch(a -> TESTS.contains(a.className().stringValue())))
                pending.add(key);
        }
        var visited = new HashSet<String>();
        while (!pending.isEmpty()) {
            var key = pending.removeFirst();
            if (!visited.add(key)) continue;
            var method = methods.get(key);
            if (method == null || method.code().isEmpty()) continue;
            for (var instruction : method.code().get()) {
                if (instruction instanceof InvokeInstruction call && reaches(call.method(),target,pending)) return;
                if (instruction instanceof InvokeDynamicInstruction dynamic) {
                    for (var arg : dynamic.invokedynamic().bootstrap().arguments())
                        if (arg instanceof MethodHandleEntry handle && reaches(handle.reference(),target,pending)) return;
                }
            }
        }
        throw new IllegalStateException("Exercise the target in " + name + " from a JUnit test: " + target);
    }

    private static boolean reaches(MemberRefEntry call, String target, Deque<String> pending) {
        var owner = call.owner().asInternalName();
        var method = call.name().stringValue();
        if (owner.equals(target + "Test")) pending.add(method + call.type().stringValue());
        return owner.equals(target) && (!target.endsWith("UseCase") || !method.equals("<init>"));
    }
}
