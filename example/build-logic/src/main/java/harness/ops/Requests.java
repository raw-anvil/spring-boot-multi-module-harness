package harness.ops;

import groovy.json.JsonSlurper;
import java.util.Map;
import java.util.UUID;
import static harness.ops.Workspace.require;

final class Requests {
    static final String COUNT = "SELECT COUNT(*) FROM partner";

    static void verify(Smoke app) throws Exception {
        var json = new JsonSlurper();
        var created = (Map<?,?>) json.parseText(app.expect(201,"/partners","{\"name\":\"Sample\"}"));
        var id = UUID.fromString(created.get("id").toString());
        var found = json.parseText(app.expect(200,"/partners/"+id,null));
        require(created.equals(Map.of("id",id.toString(),"name","Sample")) && created.equals(found),
                "Check registered and retrieved payloads");
        var saved = app.sql("SELECT name FROM partner WHERE id=UUID_TO_BIN('"+id+"') AND created_at=updated_at");
        require("Sample".equals(saved), "Missing DB row or invalid audit timestamps");
        System.out.println("MySQL: " + id + " " + saved);
        app.expect(400,"/partners","{}");
        app.expect(400,"/partners/invalid",null);
        app.expect(404,"/partners/00000000-0000-0000-0000-000000000000",null);
        require("1".equals(app.sql(COUNT)), "Expected exactly one partner");
        System.out.println("Partner API and database verified.");
    }
}
