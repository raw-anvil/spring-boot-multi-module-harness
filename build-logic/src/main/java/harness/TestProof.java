package harness;

import java.lang.classfile.ClassFile;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.constantpool.MethodHandleEntry;
import java.nio.file.Path;
import java.io.IOException;

public final class TestProof {
    public static void verify(Path classes, String name) throws IOException {
        if (!name.endsWith("UseCaseTest") && !name.contains(".domain.")) return;
        var target = name.replace('.', '/').replaceFirst("Test$", "");
        var file = classes.resolve(target + "Test.class");
        var model = ClassFile.of().parse(file);
        for (var method : model.methods()) {
            if (method.code().isEmpty()) continue;
            for (var instruction : method.code().get()) {
                if (instruction instanceof InvokeInstruction call && call.owner().asInternalName().equals(target)
                        && valid(target, call.name().stringValue())) return;
                if (instruction instanceof InvokeDynamicInstruction dynamic) {
                    for (var arg : dynamic.invokedynamic().bootstrap().arguments())
                        if (arg instanceof MethodHandleEntry ref && ref.reference().owner().asInternalName().equals(target)
                                && valid(target, ref.reference().name().stringValue())) return;
                }
            }
        }
        throw new IllegalStateException("Exercise the target in " + name + ": " + target);
    }

    private static boolean valid(String target, String method) {
        return !target.endsWith("UseCase") || !method.equals("<init>");
    }
}
