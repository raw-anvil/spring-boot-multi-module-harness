package harness;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.io.File;
import java.util.*;
import javax.tools.ToolProvider;

public final class TypedRules extends TreePathScanner<Void, Void> {
    private final Trees trees;
    private final List<String> errors = new ArrayList<>();

    private TypedRules(JavacTask task) {
        trees = Trees.instance(task);
    }

    public static void verify(Set<File> files, String path) throws Exception {
        if (files.isEmpty()) return;
        var javac = ToolProvider.getSystemJavaCompiler();
        try (var fm = javac.getStandardFileManager(null, Locale.ROOT, null)) {
            var task = (JavacTask) javac.getTask(null, fm, null,
                    List.of("-proc:none", "-classpath", path), null, fm.getJavaFileObjectsFromFiles(files));
            var units = task.parse();
            task.analyze();
            var rules = new TypedRules(task);
            units.forEach(u -> rules.scan(u, null));
            if (!rules.errors.isEmpty()) throw new IllegalStateException(String.join("\n", rules.errors));
        }
    }

    private void reject(String reason) {
        var unit = getCurrentPath().getCompilationUnit();
        var pos = trees.getSourcePositions().getStartPosition(unit, getCurrentPath().getLeaf());
        errors.add(unit.getSourceFile().getName() + ":" + unit.getLineMap().getLineNumber(pos) + " " + reason);
    }

    @Override
    public Void visitVariable(VariableTree v, Void unused) {
        var type = trees.getElement(getCurrentPath());
        if (type != null && (type.getKind().isField() || type.getKind() == javax.lang.model.element.ElementKind.PARAMETER)
                && type.asType().toString().matches("java[.]util[.]Optional(Int|Long|Double)?(<.*>)?"))
            reject("Use Optional only for returns and local variables.");
        return super.visitVariable(v, unused);
    }

    @Override
    public Void visitMethodInvocation(MethodInvocationTree tree, Void unused) {
        int operations = 0;
        var path = getCurrentPath();
        while (path.getLeaf() instanceof MethodInvocationTree call
                && call.getMethodSelect() instanceof MemberSelectTree select) {
            path = new TreePath(new TreePath(path, select), select.getExpression());
            var type = trees.getTypeMirror(path);
            if (type == null || !type.toString().startsWith("java.util.stream.")) break;
            if (trees.getElement(path) instanceof javax.lang.model.element.TypeElement) break;
            if (++operations > 4) {
                reject("Limit a stream chain to four operations including terminal.");
                break;
            }
        }
        return super.visitMethodInvocation(tree, unused);
    }
}
