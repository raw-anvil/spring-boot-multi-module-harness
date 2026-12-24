package harness.ops;

import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import static harness.ops.Workspace.*;

final class ProbeBatch {
    private static final String FIXTURES = Catalog.DIRECTORY + "fixtures/";
    private static final String REG = API + "/regression/";
    private final Workspace w;
    private final Catalog catalog;
    private final Map<String,String> env;
    private final List<String> markers = new ArrayList<>();
    private boolean architecture;

    ProbeBatch(Workspace w, Catalog catalog, Map<String,String> env) {
        this.w=w;
        this.catalog=catalog;
        this.env=env;
    }

    boolean prepare(Mutation mutation) throws Exception {
        boolean arch = mutation.task().equals(":" + API + ":test");
        if (!arch && !mutation.task().startsWith(":" + API + ":integrationTest")) return false;
        require(mutation.checks().size()==1, "One isolated diagnostic per fixture");
        architecture = arch;
        var id = mutation.checks().keySet().iterator().next();
        var expected = catalog.rules.get(id).diagnostic();
        var files = mutation.apply(w);
        String dir = REG + (arch ? "arch/" : "db/") + id + "/";
        if (arch) snapshot(dir);
        else {
            require(files.size()==1, "One database mutation per case");
            var file = files.entrySet().iterator().next();
            var body = w.read(file.getKey());
            if (file.getKey().endsWith(".yml")) {
                dir = REG;
                w.write(REG + "application.yml", body);
            } else {
                require(body.startsWith(file.getValue()), "Keep baseline SQL");
                var sql = body.substring(file.getValue().length()).strip();
                var table = Pattern.compile("CREATE TABLE (\\w+) \\(.*\\);").matcher(sql);
                require(table.matches(),sql);
                w.write(dir + "table",table.group(1));
                w.write(dir + "sql",sql);
            }
        }
        w.write(dir + "expected",expected);
        markers.add(dir + "passed");
        for (var file : files.entrySet()) {
            if (file.getValue()==null) Files.delete(w.path(file.getKey()));
            else w.write(file.getKey(),file.getValue());
        }
        return true;
    }

    private void snapshot(String dir) throws Exception {
        for (var module : MODULES) {
            try (var paths = Files.walk(w.path(module + "/src/main/java"))) {
                for (var path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                    var text = Files.readString(path);
                    var pkg = Pattern.compile("package ([\\w.]+);").matcher(text);
                    require(pkg.find(),"No package: " + path);
                    w.write(dir + "src/" + pkg.group(1) + "/" + path.getFileName(), text);
                }
            }
        }
    }

    void verify() throws Exception {
        if (markers.isEmpty()) return;
        if (architecture) {
            w.write(API + "/src/test/java/" + BASE + "/architecture/ArchitectureProbe.java",
                    w.read(FIXTURES + "ArchitectureProbe.java"));
            Files.writeString(w.path(API + "/build.gradle.kts"),
                    "\ntasks.test { systemProperty(\"fixtureClasspath\", classpath.asPath) }\n",StandardOpenOption.APPEND);
        } else {
            var test = API + "/src/integrationTest/java/" + BASE + "/PartnerApiIntegrationTest.java";
            var body = w.read(test).stripTrailing().replace("DB.start();",
                    "DB.withTmpFs(java.util.Map.of(\"/var/lib/mysql\", \"rw\")); DB.start();");
            w.write(test, body.substring(0,body.length()-1) + w.read(FIXTURES + "schema.txt") + "}\n");
        }
        var task = architecture ? "test" : "integrationTest";
        var selector = architecture ? "*ArchitectureProbe" : "*PartnerApiIntegrationTest.isolated*";
        var result = w.run(List.of("./gradlew",":"+API+":"+task,"--tests",selector,"--console=plain"),env,"");
        require(result.code()==0,result.output());
        for (var path : markers) require(Files.isRegularFile(w.path(path)), "Missing proof: " + path);
    }
}
