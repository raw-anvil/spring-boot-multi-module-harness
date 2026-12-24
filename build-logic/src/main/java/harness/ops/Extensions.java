package harness.ops;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import static harness.ops.Workspace.*;

final class Extensions {
    private static final List<String> ROLES = List.of("batch", "client-ai", "client-customer",
            "client-mail", "messaging", "worker");
    private static final String API_BUILD = API + "/build.gradle.kts";

    static void install(Workspace project) throws Exception {
        var overlay = project.path("example/extensions");
        Workspace.copy(overlay.resolve("docs"), project.path("docs"), false);
        var policy = "build-logic/src/main/java/harness/ExtensionLayout.java";
        Files.copy(overlay.resolve(policy), project.path(policy), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        for (var module : List.of(API, PROJECT + "-application")) {
            Workspace.copy(overlay.resolve(module + "/src"), project.path(module + "/src"), false);
        }
        var settings = new StringBuilder(project.read("settings.gradle.kts"));
        var dependencies = new StringBuilder(project.read(API_BUILD)).append("\ndependencies {\n");
        for (var role : ROLES) {
            var name = PROJECT + "-" + role;
            Workspace.copy(overlay.resolve(name), project.path(name), false);
            require(Files.isRegularFile(project.path(name + "/build.gradle.kts")), "Missing " + name);
            settings.append("include(\"").append(name).append("\")\n");
            dependencies.append("    runtimeOnly(project(\":").append(name).append("\"))\n");
        }
        project.write("settings.gradle.kts", settings.toString());
        project.write(API_BUILD, dependencies.append("}\n").toString());
    }

    static void verify(Workspace project) throws Exception {
        var test = API + "/build/test-results/test/TEST-" + PACKAGE + ".supportcase.ExtensionFlowTest.xml";
        require(Files.isRegularFile(project.path(test)), "Run ExtensionFlowTest");
        var client = PROJECT + "-client-ai";
        project.write(API_BUILD, project.read(API_BUILD) + "\ndependencies { implementation(project(\":" + client + "\")) }\n");
        project.write(client + "/src/main/java/" + BASE + "/supportcase/infra/mail/Wrong.java",
                "package " + PACKAGE + ".supportcase.infra.mail;\nclass Wrong {}\n");
        var result = project.run(List.of("./gradlew", "modulesCheck", ":" + client + ":sourcesCheck",
                "--continue", "--console=plain", "--max-workers=2"), Map.of(), "");
        require(result.code() != 0 && result.output().contains("api: use only [application] on the compile path")
                && result.output().contains("Wrong.java: Use " + PACKAGE + ".<feature>.infra.ai"),
                "Expected API compile and adapter package failures.\n" + result.output());
        System.out.println("Extension flow and both negative boundary checks verified");
    }
}
