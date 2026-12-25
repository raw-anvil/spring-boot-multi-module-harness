package harness;

import java.io.File;
import java.io.IOException;
import java.lang.classfile.*;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.classfile.instruction.ConstantInstruction.LoadConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

public final class IntegrationProof {
    private static void verifyMockCalls(Path path, CodeModel code) {
        Instruction previous = null;
        for (var element : code) {
            if (!(element instanceof Instruction instruction)) continue;
            if (instruction instanceof InvokeInstruction call && call.owner().asInternalName().equals("org/mockito/Mockito")
                    && call.name().equalsString("mock") && previous instanceof LoadConstantInstruction constant
                    && constant.constantEntry() instanceof ClassEntry target) {
                require(!STORE.matcher(target.asSymbol().descriptorString()).matches(),
                        path + ": Use real storage in integrationTest. Stub only the external service.");
            }
            previous = instruction;
        }
    }

    private static final Pattern HTTP = Pattern.compile(
            "java/net/http/HttpClient|org/springframework/.*/(MockMvc|WebTestClient|RestTestClient|TestRestTemplate|RestClient)|io/restassured/RestAssured");
    private static final Pattern STORE = Pattern.compile(
            ".*(Repository|Reader|DataSource|EntityManager|JdbcTemplate|JdbcClient|JdbcOperations);");
    private static final Set<String> MOCK = Set.of("Lorg/mockito/Mock;",
            "Lorg/springframework/test/context/bean/override/mockito/MockitoBean;",
            "Lorg/springframework/boot/test/mock/mockito/MockBean;");
    private static final Set<String> TX = Set.of("Lorg/springframework/transaction/annotation/Transactional;",
            "Ljakarta/transaction/Transactional;", "Lorg/springframework/test/annotation/Rollback;");

    public static void verify(boolean ran, boolean filtered, Set<File> classpath, Set<File> roots) throws IOException {
        require(ran && !filtered, "Run the full integrationTest task in check without filters or exclusions.");
        for (var file : classpath) {
            require(!file.getName().matches("h2(-[0-9].*)?\\.jar"), "Use MySQL Testcontainers instead of H2 in integrationTest.");
        }
        for (var root : roots) {
            if (!root.isDirectory()) continue;
            try (var files = Files.walk(root.toPath())) {
                for (var path : files.filter(p -> p.toString().endsWith(".class")).toList()) inspect(path);
            }
        }
    }

    private static void inspect(Path path) throws IOException {
        var type = ClassFile.of().parse(path);
        var elements = new ArrayList<AttributedElement>();
        elements.add(type);
        elements.addAll(type.methods());
        elements.addAll(type.fields());
        for (var method : type.methods()) method.code().ifPresent(code -> verifyMockCalls(path, code));
        boolean http = false;
        for (var entry : type.constantPool()) {
            if (entry instanceof ClassEntry c && HTTP.matcher(c.asInternalName()).matches()) http = true;
            if (entry instanceof Utf8Entry text && text.stringValue().startsWith("jdbc:h2:"))
                throw new IllegalStateException(path + ": Use MySQL Testcontainers instead of H2 in integrationTest.");
        }
        for (var element : elements) {
            var annotations = element.findAttribute(Attributes.runtimeVisibleAnnotations());
            if (annotations.isEmpty()) continue;
            for (var annotation : annotations.get().annotations()) {
                var name = annotation.className().stringValue();
                require(!http || !TX.contains(name), path + ": Remove test transactions from HTTP tests. Verify committed state independently.");
                if (MOCK.contains(name)) {
                    boolean store = element instanceof FieldModel field && STORE.matcher(field.fieldType().stringValue()).matches();
                    for (var pair : annotation.elements()) store |= storageType(pair.value());
                    require(!store, path + ": Use real storage in integrationTest. Stub only the external service.");
                }
            }
        }
    }

    private static boolean storageType(AnnotationValue value) {
        if (value instanceof AnnotationValue.OfArray array) return array.values().stream().anyMatch(IntegrationProof::storageType);
        return value instanceof AnnotationValue.OfClass cls && STORE.matcher(cls.className().stringValue()).matches();
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalStateException(message);
    }
}
