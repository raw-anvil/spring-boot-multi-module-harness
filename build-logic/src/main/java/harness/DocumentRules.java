package harness;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreeScanner;
import java.io.File;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.tools.ToolProvider;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.Heading;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Paragraph;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;

public final class DocumentRules extends AbstractVisitor {
    private final Path root;
    private final Path file;
    private final Set<String> symbols;
    private final List<String> errors;
    private boolean related;
    private int section;

    private DocumentRules(Path root, Path file, Set<String> symbols, List<String> errors) {
        this.root = root;
        this.file = file;
        this.symbols = symbols;
        this.errors = errors;
    }

    public static void verify(File project, Set<File> sources) throws IOException {
        var root = project.toPath();
        var symbols = declarations(sources);
        var parser = Parser.builder().build();
        var errors = new ArrayList<String>();
        var pages = new ArrayList<Path>();
        pages.add(root.resolve("AGENTS.md"));
        try (var paths = Files.walk(root.resolve("docs"))) {
            paths.filter(p -> p.toString().endsWith(".md") && Files.isRegularFile(p)).forEach(pages::add);
        }
        for (var page : pages) {
            if (!Files.isRegularFile(page)) {
                errors.add("Restore " + root.relativize(page));
                continue;
            }
            parser.parse(Files.readString(page)).accept(new DocumentRules(root, page, symbols, errors));
        }
        if (!errors.isEmpty()) throw new IllegalStateException(String.join("\n", errors));
    }

    private static Set<String> declarations(Set<File> sources) throws IOException {
        var names = new HashSet<String>();
        var compiler = ToolProvider.getSystemJavaCompiler();
        try (var fm = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            var task = (JavacTask) compiler.getTask(null, fm, null, List.of("-proc:none"), null,
                    fm.getJavaFileObjectsFromFiles(sources));
            for (var unit : task.parse()) {
                new TreeScanner<Void, String>() {
                    @Override
                    public Void visitClass(ClassTree type, String parent) {
                        var name = type.getSimpleName().toString();
                        if (name.isEmpty()) return null;
                        var qualified = parent + "." + name;
                        var pkg = unit.getPackageName().toString();
                        var business = pkg.startsWith("com.rawanvil.harness.") ?
                                pkg.substring("com.rawanvil.harness.".length()).split("[.]")[0] : "";
                        names.add(business + ":" + name);
                        names.add(qualified);
                        for (var member : type.getMembers()) {
                            if (member instanceof MethodTree method) {
                                names.add(business + ":" + name + "." + method.getName());
                                names.add(qualified + "." + method.getName());
                            }
                            if (member instanceof ClassTree nested) scan(nested, qualified);
                        }
                        return null;
                    }
                }.scan(unit, String.valueOf(unit.getPackageName()));
            }
        }
        return names;
    }

    @Override
    public void visit(Link link) {
        checkLink(link.getDestination());
        super.visit(link);
    }

    @Override
    public void visit(Image image) {
        checkLink(image.getDestination());
    }

    private void checkLink(String destination) {
        var path = destination.split("[?#]", 2)[0];
        if (path.isEmpty() || path.startsWith("//") || path.matches("[a-zA-Z][a-zA-Z0-9+.-]*:.*")) return;
        try {
            var decoded = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
            var target = (decoded.startsWith("/") ? root.resolve(decoded.substring(1)) :
                    file.getParent().resolve(decoded)).normalize();
            if (target.startsWith(root) && Files.isRegularFile(target)) return;
        } catch (IllegalArgumentException invalidPath) {
            errors.add(root.relativize(file) + " invalid local path: " + destination);
            return;
        }
        errors.add(root.relativize(file) + " missing local file: " + destination);
    }

    @Override
    public void visit(Heading heading) {
        if (heading.getLevel() <= section) section = 0;
        if (heading.getFirstChild() instanceof Text text && text.getLiteral().strip().startsWith("관련 코드"))
            section = heading.getLevel();
        super.visit(heading);
        related = false;
    }

    @Override
    public void visit(Paragraph paragraph) {
        related = false;
        super.visit(paragraph);
        related = false;
    }

    @Override
    public void visit(Text text) {
        var raw = text.getLiteral().stripLeading();
        if (file.startsWith(root.resolve("docs/domain")) && (section > 0 || related || raw.startsWith("관련 코드"))) {
            var missing = java.util.regex.Pattern.compile("[A-Z][a-zA-Z0-9_]*(?:[.#][a-zA-Z0-9_]+)*").matcher(raw);
            while (missing.find()) errors.add(root.relativize(file) + " wrap Java reference in backticks: " + missing.group());
        }
        if (text.getLiteral().stripLeading().startsWith("관련 코드")) related = true;
    }

    @Override
    public void visit(Code code) {
        if ((!related && section == 0) || !file.startsWith(root.resolve("docs/domain"))) return;
        var ref = code.getLiteral();
        var feature = file.getFileName().toString().replaceFirst("[.]md$", "");
        boolean rootTest = ref.startsWith("com.rawanvil.harness." + Character.toUpperCase(feature.charAt(0))
                + feature.substring(1)) && ref.contains("IntegrationTest");
        var scoped = rootTest || ref.startsWith("com.rawanvil.harness." + feature + ".") ? ref : feature + ":" + ref;
        if (!symbols.contains(scoped.replace('#', '.').replaceFirst("\\(\\)$", "")))
            errors.add(root.relativize(file) + " missing Java declaration: " + ref);
    }
}
