package harness.ops;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import org.gradle.tooling.BuildException;
import org.gradle.tooling.GradleConnector;
import org.gradle.tooling.ProjectConnection;

final class FixtureBuild implements AutoCloseable {
    private final ProjectConnection connection;
    private final Map<String,String> environment;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();

    FixtureBuild(Workspace project, Map<String,String> env, Path installation, Path home) {
        environment = new HashMap<>(System.getenv());
        environment.putAll(env);
        connection = GradleConnector.newConnector()
                .useInstallation(installation.toFile())
                .useGradleUserHomeDir(Path.of(env.getOrDefault("GRADLE_USER_HOME",home.toString())).toFile())
                .forProjectDirectory(project.root().toFile()).connect();
    }

    Workspace.Result run(String... tasks) {
        var log = new ByteArrayOutputStream();
        var cancellation = GradleConnector.newCancellationTokenSource();
        var timeout = timer.schedule(cancellation::cancel,300,TimeUnit.SECONDS);
        int code = 0;
        try {
            connection.newBuild().forTasks(tasks).withArguments("--console=plain","--continue")
                    .setEnvironmentVariables(environment).setStandardOutput(log).setStandardError(log)
                    .withCancellationToken(cancellation.token()).run();
        } catch (BuildException failure) {
            code = 1;
        } finally {
            timeout.cancel(false);
        }
        return new Workspace.Result(code,log.toString(StandardCharsets.UTF_8));
    }

    @Override public void close() {
        timer.shutdownNow();
        connection.close();
    }
}
