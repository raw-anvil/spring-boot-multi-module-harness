package harness.ops;

import groovy.json.JsonOutput;
import groovy.json.JsonSlurper;
import java.io.IOException;

final class JsonFiles {
    static Object read(Workspace workspace, String name) throws IOException {
        return new JsonSlurper().parseText(workspace.read(name));
    }

    static void report(Workspace workspace, String name, Object data) throws IOException {
        workspace.write("build/reports/harness/" + name + ".json", JsonOutput.prettyPrint(JsonOutput.toJson(data)));
    }
}
