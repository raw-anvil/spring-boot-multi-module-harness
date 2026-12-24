package harness.ops;

import java.nio.file.Path;

public final class Verify {
    public static void main(String[] args) throws Exception {
        var workspace = new Workspace(Path.of("").toAbsolutePath());
        switch (args[0]) {
            case "example" -> workspace.example("check");
            case "exampleVerify" -> workspace.example("verifyApp");
            case "harnessTest" -> HarnessTest.run(workspace, args[1]);
            case "regressionTest" -> new Regression(workspace, Path.of(args[2]), Path.of(args[3])).run(args[1]);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }
}
