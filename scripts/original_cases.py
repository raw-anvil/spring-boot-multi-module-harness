"""Negative probes. Run only inside the disposable copy created by regression.py."""
import os
import re
import batches
import catalog
import subprocess
from pathlib import Path

seen = set()
contracts = catalog.cases()


def record(label, rule, match, needle):
    entry = catalog.contract(contracts, label, needle)
    if label in seen or not match:
        raise RuntimeError(
            f"[{entry['id']}] {label} ({rule}): duplicate or missing diagnostic {needle}. {entry['fix']}"
        )
    seen.add(label)
    print(f"PASS {label}: {rule}", flush=True)


def exercise(task, files):
    before = {p: p.read_bytes() if p.exists() else None for p in files}
    try:
        for p, v in files.items():
            p.parent.mkdir(parents=True, exist_ok=True)
            if v is None:
                p.unlink()
            else:
                if before[p] == v.encode():
                    raise RuntimeError(f"Fixture did not modify {p}")
                p.write_text(v)
        hook = task == "hook"
        args = (
            [".claude/hooks/stop-check.sh"]
            if hook
            else ["./gradlew", *task.split(), "--console=plain", "--continue"]
        )
        proc = subprocess.run(
            args,
            input="{}",
            env={**os.environ, "CLAUDE_PROJECT_DIR": os.getcwd()},
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            timeout=300,
        )
        if proc.returncode != (2 if hook else 1):
            raise RuntimeError(f"Unexpected exit {proc.returncode}: {args}\n{proc.stdout[-3000:]}")
        return proc.stdout.splitlines()
    finally:
        for p, v in before.items():
            if v is None:
                p.unlink(missing_ok=True)
            else:
                p.write_bytes(v)


grouped = {}
source_groups = []


def defer_source(label, rule, needle, files):
    for group in source_groups:
        if all(
            path not in group
            and Path(str(path).replace("/main/", "/test/")).with_name(path.stem + "Test.java") not in group
            for path in files
        ):
            break
    else:
        group = {}
        source_groups.append(group)
    [(path, text)] = files.items()
    group[path] = (text, label, rule, needle)


def flush_sources():
    for group in source_groups:
        lines = exercise("sourcesCheck", {path: case[0] for path, case in group.items()})
        for path, (text, label, rule, needle) in group.items():
            location = (
                str(path).replace("/test/", "/main/").replace("Test.java", ".java")
                if text is None
                else str(path)
            )
            match = any(location in line and needle in line for line in lines)
            record(label, rule, match, needle)


def flush_grouped():
    for task, cases in grouped.items():
        files = {}
        for label, rule, needle, source, text in cases:
            name = "Probe" + label.capitalize()
            path = source.with_name(name + ".java")
            files[path] = re.sub(r"\b" + source.stem + r"\b", name, text)
        lines = exercise(task, files)
        for (label, rule, needle, _, _), path in zip(cases, files):
            match = any(path.name + ":" in line and needle in line for line in lines)
            record(label, rule, match, needle)


def run(label, rule, mutation, task, needle, files):
    if not batches.owns(task):
        return
    if task == "sourcesCheck":
        defer_source(label, rule, needle, files)
        return
    if task == ":spring-harness-domain:checkstyleMain" or task == "compileJava":
        [(source, text)] = files.items()
        if task == "compileJava":
            task = ":" + source.parts[0] + ":compileJava"
        grouped.setdefault(task, []).append((label, rule, needle, source, text))
        return

    def confirm():
        record(label, rule, True, needle)

    if batches.enqueue(task, files, needle, confirm):
        return
    lines = exercise(task, files)
    if label == "pmd" and not any("AvoidDeeplyNestedIfStmts" in line for line in lines):
        raise RuntimeError("[RULE-034] Restore the PMD nested-if guard.")
    if not any(needle in line for line in lines):
        raise RuntimeError(f"{label}: {mutation} expected {needle}\n" + "\n".join(lines[-50:]))
    record(label, rule, True, needle)


def find(name):
    return next(Path(".").glob("spring-harness-*/src/**/" + name + ".java"))


def add(n, body):
    p = find(n)
    return {p: p.read_text().rstrip()[:-1] + "\n" + body + "\n}\n"}


test = ":spring-harness-api:test"


def arch(k, r, b, n, needle):
    run(k, r, b, test, needle, add(n, b))


def check_arch():
    arch("now", "시계 주입", "void illegal() { java.time.Instant.now(); }", "PartnerController", "Clock을")
    arch("out", "표준 출력", 'void log() { System.out.println("x"); }', "PartnerEntity", "SLF4J")
    arch(
        "setter",
        "Entity setter",
        "public void setName(String name) { this.name = name; }",
        "PartnerEntity",
        "named state",
    )
    arch("domainset", "Domain setter", "public void setName(String name) {}", "Partner", "named state")
    arch(
        "field",
        "필드 주입",
        "@org.springframework.beans.factory.annotation.Autowired Clock extra;",
        "PartnerRepositoryAdapter",
        "Inject through",
    )
    arch(
        "jpa",
        "JPA 연관",
        "@jakarta.persistence.ManyToOne PartnerEntity parent;",
        "PartnerEntity",
        "Map the foreign",
    )
    p = find("PartnerRepositoryAdapter")
    run(
        "params",
        "주입 의존성",
        "RepositoryAdapter 생성자에 의존성 5개",
        test,
        "Split injected",
        {
            p: p.read_text().replace(
                "EntityManager entities, Clock clock)",
                "EntityManager entities, Clock clock, String one, Integer two, Boolean three)",
            )
        },
    )
    arch("public", "UseCase 공개 메서드", "public void extra() {}", "RegisterPartnerUseCase", "Expose one")
    arch(
        "cq",
        "Command → Query",
        "private com.rawanvil.harness.partner.application.query.PartnerReader other;",
        "RegisterPartnerUseCase",
        "Split CQRS",
    )
    arch(
        "qc",
        "Query → Command",
        "private com.rawanvil.harness.partner.application.command.RegisterPartnerUseCase other;",
        "GetPartnerUseCase",
        "Split CQRS",
    )
    arch("uc", "동일 업무 UseCase 호출", "void repeat() { execute(null); }", "GetPartnerUseCase", "Move shared")
    arch("controller", "Controller 호출 횟수", "void bypass() {}", "PartnerController", "Call one")
    arch(
        "reader",
        "Controller → Reader",
        "private com.rawanvil.harness.partner.application.query.PartnerReader reader;",
        "PartnerController",
        "Use a UseCase",
    )
    for label, name, needle in [
        ("suffix", "FooManager", "Name the responsibility"),
        ("verb", "InvalidUseCase", "Use verb"),
    ]:
        p = find("PartnerEntity").with_name(name + ".java")
        run(
            label,
            "클래스 이름",
            name,
            test,
            needle,
            {p: "package com.rawanvil.harness.partner.infra; class " + name + " {}"},
        )
    p = find("Partner").parents[2] / "other/domain/Other.java"
    run(
        "cross",
        "다른 업무 도메인",
        "other → Partner",
        test,
        "other feature",
        {
            p: "package com.rawanvil.harness.other.domain; class Other { com.rawanvil.harness.partner.domain.Partner partner; }"
        },
    )
    if batches.lane == "build":
        subprocess.run(["git", "init", "-q"], check=True)
        subprocess.run(["git", "add", "--", str(find("Partner"))], check=True)
        run("hook", "Stop 훅", "// FIXME", "hook", "WHY:", add("Partner", "// FIXME"))


def check_src():
    cases = [
        ("필드 Optional", "java.util.Optional<String> value;", "Return", "Optional only"),
        ("식별자", "Long partnerId;", "ID", "dedicated ID"),
        ("혼합 중첩", "void check() { for (;;) { if (true) break; } }", "block", "Flatten"),
        ("삼항 중첩", "int f(boolean b) { return b ? b ? 2 : 1 : 3; }", "ternary", "nest ternary"),
        ("switch 문", "void check(int n) { switch(n) { case 1: break; } }", "switch", "exhaustive"),
        ("메서드명", "void step1() {}", "step", "intent"),
        ("catch", "void check() { try {} catch (Exception e) {} }", "catch", "specific exception"),
        (
            "Stream 5개",
            "long x() {return java.util.stream.Stream.of(1).distinct().sorted().limit(3).skip(1).count();}",
            "stream",
            "four operations",
        ),
        ("주석", "// explanation", "comment", "WHY:"),
        ("TODO", "// WHY: TODO", "todo", "WHY:"),
        ("FIXME", "// WHY: FIXME", "fixme", "WHY:"),
        ("코드 주석", "// WHY: save();", "code", "WHY:"),
        ("PMD 끄기", "// WHY: NOPMD", "nopmd", "WHY:"),
        ("검사 끄기", '@SuppressWarnings("all") int x;', "suppress", "Remove @Data"),
        ("Lombok", "@lombok.Data class Data {}", "data", "Remove @Data"),
        ("javax", "javax.persistence.Entity x;", "javax", "jakarta"),
        ("상속", "class Child extends Parent {}", "base", "composition"),
        ("파일 길이", "\n" * 151, "length", "150 lines"),
        ("메서드 수", "\n".join("void f%d() {}" % i for i in range(11)), "methods", "10 methods"),
        ("공개 메서드 수", "\n".join("public void f%d() {}" % i for i in range(6)), "publics", "five methods"),
    ]
    files = {}
    for rule, body, k, needle in cases:
        n = "Negative" + k.capitalize()
        p = find("PartnerEntity").with_name(n + ".java")
        files[p] = "package com.rawanvil.harness.partner.infra;\nclass " + n + " {\n" + body + "\n}\n"
    if batches.lane == "rules":
        lines = exercise("sourcesCheck", files)
        for rule, body, k, needle in cases:
            l = next((l for l in lines if "Negative" + k.capitalize() + ".java" in l and needle in l), "")
            record(k, rule, l, needle)
    for key, name in [("domainTest", "Partner"), ("ucTest", "RegisterPartnerUseCase")]:
        p = find(name + "Test")
        run(key, "테스트 대응", p.name + " 삭제", "sourcesCheck", "Add " + name + "Test", {p: None})
    run(
        "branch",
        "Controller 분기",
        "if",
        "sourcesCheck",
        "Move branching",
        add("PartnerController", "void f() { if(true) return; }"),
    )
    for k, pkg in [
        ("package", "partnerquery.infra"),
        ("common", "common.infra"),
        ("role", "partner.application.query"),
    ]:
        p = find("PartnerEntity").parents[2] / pkg.replace(".", "/") / "Wrong.java"
        run(
            k,
            "업무 패키지",
            pkg,
            "sourcesCheck",
            "concrete package" if k == "common" else "<feature>",
            {p: "package com.rawanvil.harness." + pkg + "; class Wrong {}"},
        )
    p = find("PartnerEntity").with_name("Violations.java")
    code = """package com.rawanvil.harness.partner.infra;
class NotMatching {
    void many(int a, int b, int c, int d) {
        int x = 1; x++;
        x++;
        x++;
        x++;
        x++;
    }
    int branch(int x) {
        if (x == 0) {
            return 0;
        } else if (x == 1) {
            return 1;
        } else if (x == 2) {
            return 2;
        }
        return 3;
    }
    int fallback(int x) {
        return switch (x) {
            default -> 0;
        };
    }
    String tooLong = "LONG";
}
class Another {
}
""".replace(
        "LONG", "X" * 125
    )
    if batches.lane == "rules":
        lines = exercise(":spring-harness-storage-db:checkstyleMain", {p: code})
        for rule, body in [
            ("ParameterNumber", "인자 4개"),
            ("OneStatementPerLine", "한 줄에 2문장"),
            ("ExecutableStatementCount", "6문장"),
            ("CyclomaticComplexity", "복잡도 4"),
            ("IllegalToken", "else"),
            ("IllegalToken", "default"),
            ("LineLength", "125자 문자열"),
            ("OneTopLevelClass", "타입 2개"),
            ("OuterTypeFilename", "타입명 불일치"),
        ]:
            l = next(
                (
                    l
                    for l in lines
                    if "Violations.java:" in l and rule in l and (rule != "IllegalToken" or body in l)
                ),
                "",
            )
            record(rule + "-" + body, body, l, rule)
    for k, m, old, new, needle in [
        ("runtime", "api", "runtimeOnly", "implementation", "Keep storage-db"),
        (
            "reverse",
            "application",
            'project(":spring-harness-domain")',
            'project(":spring-harness-storage-db")',
            "use only",
        ),
        (
            "external",
            "domain",
            "",
            '\ndependencies { implementation("org.springframework:spring-core:7.0.11") }',
            "pure Java",
        ),
    ]:
        p = Path("spring-harness-" + m + "/build.gradle.kts")
        run(
            k,
            "모듈 의존",
            m + " " + new.strip(),
            "modulesCheck",
            needle,
            {p: p.read_text().replace(old, new) if old else p.read_text() + new},
        )


def check_more():
    p = next(Path(".").glob("*/src/main/resources/db/migration/V1__*.sql"))
    for k, body in [
        ("audit", "id INT"),
        ("precision", "created_at DATETIME NOT NULL, updated_at DATETIME(6) NOT NULL"),
        ("money", "created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL, price DOUBLE"),
    ]:
        run(
            k,
            "DB 스키마",
            body,
            ":spring-harness-api:integrationTest --tests *schemaContract",
            "Use required",
            {p: p.read_text() + "\nCREATE TABLE wrong (" + body + ");\n"},
        )
    p = next(Path(".").glob("*/src/main/resources/application.yml"))
    run(
        "ddl",
        "DDL 정책",
        "ddl-auto update",
        ":spring-harness-api:integrationTest --tests *schemaContract",
        "expected: <validate>",
        {p: p.read_text().replace("ddl-auto: validate", "ddl-auto: update")},
    )
    for k, body, needle, n in [
        (
            "spring",
            "org.springframework.stereotype.Service",
            "org.springframework.stereotype does not exist",
            "Partner",
        ),
        ("persistence", "jakarta.persistence.Entity", "jakarta.persistence does not exist", "Partner"),
        (
            "appdomain",
            "com.rawanvil.harness.partner.application.query.PartnerReader",
            "application.query does not exist",
            "Partner",
        ),
        (
            "storage",
            "com.rawanvil.harness.partner.infra.PartnerEntity",
            "partner.infra does not exist",
            "PartnerController",
        ),
        (
            "repository",
            "com.rawanvil.harness.partner.domain.PartnerRepository",
            "partner.domain does not exist",
            "PartnerController",
        ),
    ]:
        run(k, "컴파일 경계", n + " → " + body, "compileJava", needle, add(n, "void fail(" + body + " value) {}"))
    p = find("PartnerTest")
    run(
        "fifteen",
        "테스트 문장 수",
        "16문장",
        ":spring-harness-domain:checkstyleTest",
        "ExecutableStatementCount",
        add("PartnerTest", "    void excessive() {\n        int x = 0;\n" + "        x++;\n" * 15 + "    }"),
    )
    run(
        "methlen",
        "메서드 길이",
        "41줄",
        ":spring-harness-domain:checkstyleMain",
        "MethodLength",
        add("Partner", "    void excessive() {\n" + "\n" * 40 + "    }"),
    )
    run(
        "pmd",
        "인지 복잡도",
        "11개 if",
        ":spring-harness-domain:pmdMain",
        "CognitiveComplexity",
        add(
            "Partner",
            "    void excessive() {\n"
            + "        if (name == null) { return; }\n" * 11
            + "    }\n    void nested(boolean a, boolean b) { if (a) { if (b) { return; } } }",
        ),
    )
    p = Path("settings.gradle.kts")
    Path("extra").mkdir(exist_ok=True)
    run(
        "module",
        "모듈 개수",
        "extra 모듈",
        "modulesCheck",
        "Keep only",
        {p: p.read_text() + '\ninclude("extra")\n'},
    )
    Path("extra").rmdir()


def check_extras():
    for key, b, needle in [
        ("star", "import java.util.*;", "AvoidStarImport"),
        ("unused", "import java.util.List;", "UnusedImports"),
    ]:
        p = find("Partner")
        run(
            key,
            "import",
            b,
            ":spring-harness-domain:checkstyleMain",
            needle,
            {p: p.read_text().replace("import java.util.Objects;", b + "\nimport java.util.Objects;")},
        )
    for key, b, needle in [
        ("indent", " void f() {\n    }", "Indentation"),
        ("tab", "\tvoid f() {\n    }", "FileTabCharacter"),
        ("space", "    int f(){ return 1; }", "WhitespaceAround"),
        ("space2", "    void f(int a,int b) {\n    }", "WhitespaceAfter"),
        ("brace", "    void f() {\n        if (true) return;\n    }", "NeedBraces"),
    ]:
        run(
            key, needle, b.splitlines()[0], ":spring-harness-domain:checkstyleMain", needle, add("Partner", b)
        )
    p = find("Partner")
    run(
        "mismatch",
        "경로",
        "폴더와 package 불일치",
        "sourcesCheck",
        "Match package",
        {p: p.read_text().replace("partner.domain", "other.domain")},
    )
    run(
        "injection",
        "메서드 주입",
        "@Autowired void init(Clock c)",
        test,
        "Inject through",
        add(
            "PartnerRepositoryAdapter",
            "@org.springframework.beans.factory.annotation.Autowired void init(Clock c) {}",
        ),
    )
    run(
        "ref",
        "메서드 참조",
        "Instant::now",
        "sourcesCheck",
        "Clock",
        add("Partner", "static java.util.function.Supplier<java.time.Instant> x = java.time.Instant::now;"),
    )
    p = find("Partner").parents[2] / "other/domain/Foo.java"
    run(
        "cycle",
        "업무 순환 참조",
        "partner ↔ other",
        test,
        "Cycle detected",
        {
            p: "package com.rawanvil.harness.other.domain; public class Foo { com.rawanvil.harness.partner.domain.Partner partner; }",
            **add("Partner", "void x(com.rawanvil.harness.other.domain.Foo y) {}"),
        },
    )
    p = Path("spring-harness-api/build.gradle.kts")
    run(
        "runtimeabsent",
        "런타임 조립",
        "storage 의존 누락",
        "modulesCheck",
        "Runtime boundary: api",
        {p: p.read_text().replace('runtimeOnly(project(":spring-harness-storage-db"))', "")},
    )


def verify(folder):
    original = Path.cwd()
    if folder.resolve() == Path(__file__).resolve().parents[1] or (folder / ".git").exists():
        raise RuntimeError("Expected a disposable copy")
    os.chdir(folder)
    try:
        check_arch()
        check_src()
        check_extras()
        check_more()
        flush_sources()
        flush_grouped()
        batches.flush(folder, "arch")
        batches.flush(folder, "db")
        return seen
    finally:
        os.chdir(original)
