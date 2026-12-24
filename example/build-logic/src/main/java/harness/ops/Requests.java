package harness.ops;

import groovy.json.JsonSlurper;
import java.util.Map;
import java.util.UUID;
import static harness.ops.Workspace.require;

final class Requests {
    static final String COUNT = "SELECT COUNT(*) FROM partner";
    private static final String INPUT = "{\"name\":\"Sample\"}";

    static void verify(Smoke app) throws Exception {
        var before = Scenarios.snapshot(app,"SELECT HEX(id), name FROM partner ORDER BY id");
        app.expect(400,"/partners","{}");
        app.expect(400,"/partners/invalid",null);
        app.expect(404,"/partners/00000000-0000-0000-0000-000000000000",null);
        before.assertUnchanged(app);
        Scenarios.duringFault(app, "partner", Scenarios.Write.INSERT, () ->
                app.expect(500,"/partners",INPUT));
        before.assertUnchanged(app);

        var json = new JsonSlurper();
        var body = app.verify(201,"POST","/partners",INPUT, response -> {
            var created = (Map<?,?>) json.parseText(response);
            var id = UUID.fromString(created.get("id").toString());
            var saved = app.sql("SELECT name FROM partner WHERE id=UUID_TO_BIN('"+id+"') AND created_at=updated_at");
            return created.equals(Map.of("id",id.toString(),"name","Sample")) && "Sample".equals(saved);
        });
        var partner = (Map<?,?>) json.parseText(body);
        var path = "/partners/"+partner.get("id");
        app.verify(200,"GET",path,null, response -> partner.equals(json.parseText(response)));
        app.restart();
        app.verify(200,"GET",path,null, response -> partner.equals(json.parseText(response)));
        require("1".equals(app.sql(COUNT)), "Expected exactly one partner after restart");
        ScenarioProof.verify(app);
        System.out.println("Partner API and database verified.");
    }
}
