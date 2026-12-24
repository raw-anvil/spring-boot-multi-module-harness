package harness.ops;

import java.util.UUID;

final class Requests {
    static final String COUNT = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()";

    static void verify(Smoke app) throws Exception {
        app.expect(404,"/__harness_missing_" + UUID.randomUUID(),null);
        Workspace.require("1".equals(app.sql("SELECT 1")), "Check MySQL connectivity");
        System.out.println("HTTP request logging and MySQL verified.");
    }
}
