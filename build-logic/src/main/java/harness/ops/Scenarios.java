package harness.ops;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import static harness.ops.Workspace.require;

final class Scenarios {
    enum Write { INSERT, UPDATE, DELETE }

    interface Action { void run() throws Exception; }

    record Snapshot(String query, String rows) {
        void assertUnchanged(Smoke app) throws Exception {
            require(rows.equals(app.rows(query)), "Unexpected database change. Check rollback and ORDER BY.");
        }
    }

    static Snapshot snapshot(Smoke app, String query) throws Exception {
        return new Snapshot(query, app.rows(query));
    }

    static void duringFault(Smoke app, String table, Write write, Action attempt) throws Exception {
        require(table.matches("[a-zA-Z_][a-zA-Z_0-9]*"), "Expected a single table name");
        var trigger = "fault_" + UUID.randomUUID().toString().replace("-", "");
        app.sql("CREATE TRIGGER " + trigger + " BEFORE " + write + " ON `" + table
                + "` FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Injected write failure'");
        try {
            attempt.run();
        } finally {
            app.sql("DROP TRIGGER " + trigger);
        }
    }

    static <T> List<T> race(int count, Callable<T> operation) throws Exception {
        require(count >= 2 && count <= 64, "Use 2 to 64 concurrent requests");
        var barrier = new CyclicBarrier(count);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = new ArrayList<Future<T>>();
            for (int i = 0; i < count; i++) {
                jobs.add(pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    return operation.call();
                }));
            }
            var results = new ArrayList<T>();
            for (var job : jobs) results.add(job.get(30, TimeUnit.SECONDS));
            return results;
        }
    }
}
