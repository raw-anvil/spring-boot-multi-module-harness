package harness.ops;

import static harness.ops.Workspace.require;

final class ScenarioProof {
    private static final String APPLY = """
            START TRANSACTION;
            INSERT IGNORE INTO proof_keys VALUES (1);
            UPDATE proof_counter SET amount=amount+1 WHERE ROW_COUNT()=1;
            COMMIT;
            """;

    static void verify(Smoke app) throws Exception {
        app.sql("CREATE TABLE proof_keys (id INT PRIMARY KEY); CREATE TABLE proof_counter (amount INT);"
                + " INSERT INTO proof_counter VALUES (0)");
        try {
            var keys = Scenarios.snapshot(app, "SELECT id FROM proof_keys ORDER BY id");
            var state = Scenarios.snapshot(app, "SELECT amount FROM proof_counter");
            Scenarios.duringFault(app, "proof_counter", Scenarios.Write.UPDATE, () -> {
                try {
                    app.sql(APPLY);
                    throw new AssertionError("Fault did not interrupt the second write");
                } catch (IllegalStateException failure) {
                    require(failure.getMessage().contains("Injected write failure"), "Check trigger failure");
                }
            });
            keys.assertUnchanged(app);
            state.assertUnchanged(app);
            Scenarios.race(4, () -> app.sql(APPLY));
            try {
                state.assertUnchanged(app);
                throw new AssertionError("A changed row passed the rollback assertion");
            } catch (IllegalStateException changed) {
                require(changed.getMessage().contains("Unexpected database change"), "Check snapshot comparison");
            }
            require("1".equals(app.sql("SELECT COUNT(*) FROM proof_keys")), "Expected a single receipt");
            require("1".equals(app.sql("SELECT amount FROM proof_counter")), "Expected exactly one update");
            var after = Scenarios.snapshot(app, "SELECT amount FROM proof_counter");
            app.sql(APPLY);
            after.assertUnchanged(app);
        } finally {
            app.sql("DROP TABLE proof_keys, proof_counter");
        }
    }
}
