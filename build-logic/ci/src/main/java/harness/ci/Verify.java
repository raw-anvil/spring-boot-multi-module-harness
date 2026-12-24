package harness.ci;

import harness.ops.HarnessTest;
import harness.ops.Regression;
import harness.ops.Workspace;
import java.nio.file.Path;

public final class Verify {
    public static void main(String[] args) throws Exception {
        var workspace = new Workspace(Path.of("").toAbsolutePath());
        switch (args[0]) {
            case "exampleCi" -> workspace.example("check verifyApp");
            case "harnessTest" -> HarnessTest.run(workspace, args[1]);
            case "regressionTest" -> new Regression(workspace, Path.of(args[3]), Path.of(args[4])).run(args[2]);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }
}
