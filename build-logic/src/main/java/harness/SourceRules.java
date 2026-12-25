package harness;

import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.CatchTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import javax.lang.model.element.Modifier;
import javax.tools.ToolProvider;

public final class SourceRules extends TreeScanner<Void, Void> {
    private static final Set<Tree.Kind> BLOCKS = EnumSet.of(Tree.Kind.IF, Tree.Kind.FOR_LOOP,
            Tree.Kind.ENHANCED_FOR_LOOP, Tree.Kind.WHILE_LOOP, Tree.Kind.DO_WHILE_LOOP,
            Tree.Kind.SWITCH_EXPRESSION, Tree.Kind.TRY, Tree.Kind.SYNCHRONIZED);
    private static final Pattern TOKENS = Pattern.compile(
            "\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|//[^\\r\\n]*|/\\*[\\s\\S]*?\\*/");
    private final List<String> failures = new ArrayList<>();
    private final Set<String> jdk = new HashSet<>();
    private CompilationUnitTree unit;
    private Trees trees;
    private File file;
    private boolean main;
    private String name;
    private Tree enclosing;
    private int depth;
    private int ternary;

    public static void verify(Set<File> files) throws IOException {
        if (files.isEmpty()) return;
        var checker = new SourceRules();
        var compiler = ToolProvider.getSystemJavaCompiler();
        ModuleLayer.boot().modules().forEach(m -> checker.jdk.addAll(m.getPackages()));
        try (var fm = compiler.getStandardFileManager(null, Locale.ROOT, java.nio.charset.StandardCharsets.UTF_8)) {
            var task = (JavacTask) compiler.getTask(null, fm, null, List.of("-proc:none"), null,
                    fm.getJavaFileObjectsFromFiles(files));
            checker.trees = Trees.instance(task);
            for (var source : task.parse()) checker.inspect(source);
        }
        if (!checker.failures.isEmpty()) throw new IllegalStateException(String.join("\n", checker.failures));
    }

    private void inspect(CompilationUnitTree source) throws IOException {
        unit = source;
        file = new File(unit.getSourceFile().toUri());
        name = file.getName().replace(".java", "");
        main = file.toString().contains("/src/main/java/");
        var content = Files.readString(file.toPath());
        if (main && content.lines().count() > 150) fail(unit, "Split files over 150 lines by responsibility.");
        var pkg = String.valueOf(unit.getPackageName());
        if (!file.getParent().endsWith("/java/" + pkg.replace('.', '/'))) fail(unit, "Match package to path.");
        if (pkg.matches(".*\\.(common|util|core)(\\..*)?")) fail(unit, "Name a concrete package.");
        if (main) Layout.verify(file, name, pkg, unit, failures);
        var tokens = TOKENS.matcher(content);
        while (tokens.find()) {
            var text = tokens.group();
            if (!text.startsWith("/")) continue;
            if (!text.matches("// WHY: \\S.*") || text.matches(
                    "(?is).*(TODO|FIXME|NOPMD|CHECKSTYLE|noinspection|@formatter|;\\s*$|[{}]|\\w+\\(.*\\)\\s*$).*"))
                failures.add(file + ":" + unit.getLineMap().getLineNumber(tokens.start())
                        + " Only // WHY: external constraint is allowed. Remove code and suppression directives.");
        }
        scan(unit, null);
    }

    private boolean constant(Tree value) {
        return switch (value) {
            case LiteralTree literal -> true;
            case com.sun.source.tree.ParenthesizedTree p -> constant(p.getExpression());
            case com.sun.source.tree.BinaryTree b -> constant(b.getLeftOperand()) && constant(b.getRightOperand());
            case com.sun.source.tree.UnaryTree u -> constant(u.getExpression());
            case com.sun.source.tree.TypeCastTree c -> constant(c.getExpression());
            default -> false;
        };
    }

    private void checkAssertion(MethodInvocationTree call) {
        var method = call.getMethodSelect().toString().replaceFirst(".*[.]", "");
        var args = call.getArguments();
        if (args.isEmpty()) return;
        if (method.matches("assert(True|False|Null|NotNull)") && constant(args.getFirst()))
            fail(call, "Assert an observed result instead of a constant.");
        if (!method.matches("assert(Equals|NotEquals|Same|NotSame|ArrayEquals)") || args.size() < 2) return;
        var left = args.getFirst();
        var right = args.get(1);
        if ((constant(left) && constant(right))
                || (left instanceof IdentifierTree && left.toString().equals(right.toString())))
            fail(call, "Assert an observed result instead of a constant.");
    }

    private boolean isAdvice() {
        return name.equals("ApiExceptionHandler") && unit.getPackageName().toString().equals("com.rawanvil.harness")
                && unit.getTypeDecls().getFirst() instanceof ClassTree t
                && t.getModifiers().getAnnotations().stream().anyMatch(a ->
                a.getAnnotationType().toString().matches("(.*[.])?(Rest)?ControllerAdvice"));
    }

    private void fail(Tree tree, String message) {
        var pos = trees.getSourcePositions().getStartPosition(unit, tree);
        failures.add(file + ":" + unit.getLineMap().getLineNumber(Math.max(0, pos)) + " " + message);
    }

    @Override
    public Void scan(Tree tree, Void unused) {
        if (tree == null) return null;
        boolean block = BLOCKS.contains(tree.getKind());
        boolean choice = tree.getKind() == Tree.Kind.CONDITIONAL_EXPRESSION;
        if (block && ++depth > (main ? 2 : 3)) fail(tree, "Flatten nested control flow with guard returns.");
        if (choice && ++ternary > 1) fail(tree, "Do not nest ternary operators.");
        boolean decision = choice || tree.getKind() == Tree.Kind.IF || tree.getKind() == Tree.Kind.SWITCH_EXPRESSION;
        if (main && name.endsWith("Batch") && (block || choice)) fail(tree, "Move branching out of Batch.");
        if (main && name.endsWith("Worker") && decision) fail(tree, "Move branching out of Worker.");
        if (tree instanceof SwitchTree) fail(tree, "Use an exhaustive switch expression.");
        if (main && name.endsWith("Controller") && (block || choice)) fail(tree, "Move branching out of Controller.");
        if (tree instanceof CatchTree caught && file.getPath().contains("/src/integrationTest/")
                && caught.getBlock().getStatements().isEmpty())
            fail(tree, "Use assertThrows instead of swallowing integration failures.");
        if (tree instanceof CatchTree c && !isAdvice()
                && c.getParameter().getType().toString().matches(".*\\bException\\b.*"))
            fail(tree, "Catch a specific exception.");
        if (tree instanceof AnnotationTree a && a.getAnnotationType().toString().matches("(.*\\.)?(Data|SuppressWarnings|Disabled)"))
            fail(tree, "Remove @Data or @SuppressWarnings or @Disabled.");
        if (tree instanceof MemberSelectTree m && m.toString().startsWith("javax.")
                && !jdk.contains(m.getExpression().toString()) && !jdk.contains(m.toString())
                && m.getIdentifier().toString().matches("[A-Z].*")) fail(tree, "Use jakarta.* outside JDK packages.");
        if (!main && tree instanceof MethodInvocationTree assertion) checkAssertion(assertion);
        if (tree instanceof MethodInvocationTree call && Expressions.longStream(call))
            fail(call, "Limit a stream chain to four operations including terminal.");
        if (tree instanceof MemberReferenceTree ref && ref.getName().contentEquals("now"))
            fail(ref, "Pass an injected Clock to now().");
        if (tree instanceof VariableTree v && (enclosing instanceof ClassTree || enclosing instanceof MethodTree
                || enclosing instanceof com.sun.source.tree.LambdaExpressionTree)
                && String.valueOf(v.getType()).matches(".*\\bOptional(Int|Long|Double)?\\b.*")) fail(v, "Use Optional only for returns and local variables.");
        var previous = enclosing;
        enclosing = tree;
        super.scan(tree, unused);
        enclosing = previous;
        if (block) depth--;
        if (choice) ternary--;
        return null;
    }

    @Override
    public Void visitVariable(VariableTree v, Void unused) {
        var type = String.valueOf(v.getType());
        if (main && type.matches("(java.lang.)?(Long|long)") && v.getName().toString().matches("id|.*Id"))
            fail(v, "Use a dedicated ID type.");
        return super.visitVariable(v, unused);
    }

    @Override
    public Void visitClass(ClassTree type, Void unused) {
        var parent = type.getExtendsClause();
        if (main && parent != null && !parent.toString().matches("(java.lang.)?(Runtime)?Exception"))
            fail(type, "Use composition instead of a shared superclass.");
        var methods = type.getMembers().stream().filter(MethodTree.class::isInstance).map(MethodTree.class::cast)
                .filter(m -> m.getReturnType() != null).toList();
        if (main && methods.size() > 10) fail(type, "Split classes with over 10 methods.");
        if (main && methods.stream().filter(m -> m.getModifiers().getFlags().contains(Modifier.PUBLIC)).count() > 5)
            fail(type, "Limit the public API to five methods.");
        return super.visitClass(type, unused);
    }

    @Override
    public Void visitMethod(MethodTree method, Void unused) {
        if (main && method.getName().toString().matches("id|.*Id") &&
                String.valueOf(method.getReturnType()).matches("(java.lang.)?(Long|long)"))
            fail(method, "Use a dedicated ID type.");
        if (!main && method.getBody() != null && method.getBody().getStatements().isEmpty()
                && method.getModifiers().getAnnotations().stream().anyMatch(a -> a.toString().contains("Test")))
            fail(method, "Write a nonempty test.");
        if (method.getName().toString().matches("step\\d+|doProcess|handleInternal"))
            fail(method, "Use a name describing intent.");
        return super.visitMethod(method, unused);
    }
}
