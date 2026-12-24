package harness.ops;

import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import static harness.ops.Workspace.*;

public final class Catalog {
    static final String DIRECTORY = "config/regression/";
    static final String FILE = "config/rules.tsv";
    static final Map<String,String> LANES = Map.of("architecture","ARCH","db","DB","rules","RULE","build","BUILD","example","EX");
    record Rule(String id, String label, String check, String diagnostic, String valid, String fix) {}
    final Map<String,Rule> rules;

    public Catalog(Workspace w, String base) throws Exception {
        rules = parse(w.read(FILE));
        if (!base.isBlank()) {
            require(base.matches("HEAD|[0-9a-f]{40}"), "Expected base commit SHA");
            if (!w.exec("git","ls-tree",base,"--",FILE).isBlank())
                compare(parse(w.exec("git","show",base + ":" + FILE)), rules);
        }
        validate(w, rules);
        tools(w, "config/checkstyle/checkstyle.xml", "module", "name", "checkstyle");
        tools(w, "config/pmd.xml", "rule", "ref", "pmdMain");
    }

    static Map<String,Rule> parse(String text) {
        var rows = new LinkedHashMap<String,Rule>();
        var lines = text.lines().iterator();
        require(lines.next().equals("id\tcase\tcheck\tdiagnostic\tvalid\tfix"), "Restore catalog header");
        while (lines.hasNext()) {
            var cells = lines.next().split("\t", -1);
            require(cells.length == 6 && Arrays.stream(cells).noneMatch(String::isBlank), "Fill every catalog column");
            var rule = new Rule(cells[0],cells[1],cells[2],cells[3],cells[4],cells[5]);
            require(rows.put(rule.id, rule) == null, "Duplicate rule " + rule.id);
        }
        return rows;
    }

    static void compare(Map<String,Rule> old, Map<String,Rule> current) {
        old.forEach((id, before) -> {
            var now = current.get(id);
            require(now != null && sameCase(before, now) && before.check.equals(now.check)
                    && sameDiagnostic(before, now) && before.valid.equals(now.valid),
                    "Restore existing contract " + id + " and add a new ID.");
        });
    }

    private static boolean sameCase(Rule before, Rule now) {
        if (before.label.equals(now.label)) return true;
        return switch (before.id) {
            case "RULE-001" -> before.label.equals("CyclomaticComplexity-복잡도 4") && now.label.equals("CyclomaticComplexity-복잡도 6");
            case "RULE-002" -> before.label.equals("ExecutableStatementCount-6문장") && now.label.equals("ExecutableStatementCount-11문장");
            case "RULE-010" -> before.label.equals("ParameterNumber-인자 4개") && now.label.equals("ParameterNumber-인자 5개");
            case "RULE-023" -> before.label.equals("fifteen") && now.label.equals("twentySix");
            default -> false;
        };
    }

    private static boolean sameDiagnostic(Rule before, Rule now) {
        if (before.diagnostic.equals(now.diagnostic)) return true;
        return before.id.equals("RULE-051") && before.diagnostic.equals("Add RegisterPartnerUseCaseTest")
                && now.diagnostic.equals("Add PartnerRegisterUseCaseTest");
    }

    static void validate(Workspace w, Map<String,Rule> rows) throws Exception {
        var expected = (Map<?,?>) w.json(DIRECTORY + "expected.json");
        require(expected.keySet().equals(LANES.keySet()), "Regression lane mismatch");
        var labels = new HashMap<String,String>();
        int[] counts = new int[6];
        for (var lane : LANES.keySet()) {
            var groups = (List<?>) expected.get(lane);
            require(groups.size() == counts.length, "Restore all regression groups");
            for (int i = 0; i < counts.length; i++) {
                for (var label : (List<?>) groups.get(i)) {
                    require(labels.put(label.toString(), LANES.get(lane)) == null, "Duplicate case " + label);
                    counts[i]++;
                }
            }
        }
        require(counts[0] == 80 && counts[1] == 13 && counts[2] == 34 && counts[3] == 3 && counts[4] == 10
                && counts[5] == 3 && rows.size() == 143,
                "Restore all 80 + 13 + 34 + 3 + 10 + 3 cases");
        for (var rule : rows.values()) {
            var prefix = labels.remove(rule.label);
            require(prefix != null && rule.id.matches(prefix + "-[0-9]{3}"), "Wrong case or lane " + rule.id);
            String valid = prefix.equals("EX") ? "exampleFastCheck" : rule.check.equals("Stop") ? "cleanStop" : prefix.equals("DB") ? "schemaContract" : "fastCheck";
            require(valid.equals(rule.valid), "Restore positive control for " + rule.id);
        }
    }

    private void tools(Workspace w, String file, String element, String attribute, String check) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
        var nodes = factory.newDocumentBuilder().parse(w.path(file).toFile()).getElementsByTagName(element);
        var enabled = new HashSet<String>();
        for (int i=0; i<nodes.getLength(); i++) {
            var value = nodes.item(i).getAttributes().getNamedItem(attribute).getNodeValue();
            enabled.add(value.substring(value.lastIndexOf('/')+1));
        }
        enabled.removeAll(Set.of("Checker","TreeWalker"));
        var covered = new HashSet<String>();
        for (var rule : rules.values()) if (rule.check.startsWith(check)) covered.add(rule.diagnostic);
        if (covered.contains("CognitiveComplexity")) covered.add("AvoidDeeplyNestedIfStmts");
        require(enabled.equals(covered), file + " and probes differ: " + enabled + " vs " + covered);
    }
}
