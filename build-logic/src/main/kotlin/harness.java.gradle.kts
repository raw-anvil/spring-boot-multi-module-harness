import javax.xml.parsers.DocumentBuilderFactory
import org.gradle.api.artifacts.VersionCatalogsExtension

plugins {
    java
    checkstyle
    pmd
}
val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))
dependencies {
    testImplementation(platform(catalog.findLibrary("bom").get()))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
checkstyle {
    toolVersion = catalog.findVersion("checkstyle").get().requiredVersion
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
    maxWarnings = 0
}
tasks.withType<Checkstyle>().configureEach {
    configProperties = mapOf("limit" to if (name.endsWith("Main")) "10" else "25")
}
pmd {
    toolVersion = catalog.findVersion("pmd").get().requiredVersion
    ruleSets = emptyList()
    ruleSetFiles = files(rootProject.file("config/pmd.xml"))
    isConsoleOutput = true
}
tasks.register("fastCheck") {
    dependsOn("test", tasks.withType<Checkstyle>(), tasks.withType<Pmd>())
}

val authored = fileTree("src") { include("*/java/**/*.java") }
val sourcesCheck = tasks.register("sourcesCheck") {
    inputs.files(authored)
    doLast { harness.SourceRules.verify(authored.files) }
}
tasks.named("fastCheck") { dependsOn(sourcesCheck) }

val production = sourceSets.main.get()
val typedCheck = tasks.register("typedCheck") {
    dependsOn("compileJava")
    val sources = fileTree("src/main/java") { include("**/*.java") }
    inputs.files(sources, production.compileClasspath)
    doLast { harness.TypedRules.verify(sources.files, production.compileClasspath.asPath) }
}
fun executionGuard(taskName: String, guard: String) = tasks.register(guard) {
    dependsOn(taskName)
    val results = layout.buildDirectory.dir("test-results/$taskName")
    doLast {
        val reports = results.get().asFileTree.matching { include("TEST-*.xml") }.files
        val passed = reports.map {
            val suite = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement
            if (taskName == "integrationTest") {
                check(suite.getElementsByTagName("testcase").length == suite.getAttribute("tests").toInt() &&
                    listOf("failure", "error", "skipped").all { tag -> suite.getElementsByTagName(tag).length == 0 }) {
                    "Restore all passing integration test cases in ${it.name}"
                }
            }
            check(suite.getAttribute("skipped") == "0" && suite.getAttribute("tests").toInt() > 0) {
                "Run all tests: ${it.name}"
            }
            suite.getAttribute("name")
        }
        fileTree("src/$taskName/java").matching { include("**/*Test.java") }.forEach {
            val expected = it.relativeTo(file("src/$taskName/java")).invariantSeparatorsPath.removeSuffix(".java").replace('/', '.')
            check(expected in passed) { "No executed JUnit test for $expected" }
            if (taskName == "test" && file("src/main/java/" + expected.replace('.', '/').removeSuffix("Test") + ".java").exists()) {
                harness.TestProof.verify(layout.buildDirectory.dir("classes/java/test").get().asFile.toPath(), expected)
            }
        }
        if (taskName == "integrationTest") {
            val run = tasks.named<Test>(taskName).get()
            harness.IntegrationProof.verify(run.state.executed && !run.state.skipped,
                run.filter.includePatterns.isNotEmpty() || run.filter.excludePatterns.isNotEmpty() ||
                    run.includes.isNotEmpty() || run.excludes.isNotEmpty() ||
                    (run.options as org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions).let {
                        it.includeTags.isNotEmpty() || it.excludeTags.isNotEmpty()
                    }, run.classpath.files, run.testClassesDirs.files)
            check(passed.isNotEmpty()) { "Restore integration tests" }
        } else if (project.name.endsWith("-api")) {
            check("com.rawanvil.harness.architecture.ArchitectureTest" in passed) { "Restore ArchitectureTest" }
        }
    }
}
val tested = executionGuard("test", "verifyTestExecution")
tasks.named("fastCheck") { dependsOn(typedCheck, tested) }
if (project.name.endsWith("-api")) {
    tasks.withType<Test>().matching { it.name == "integrationTest" }.configureEach {
        outputs.upToDateWhen { false }
    }
    val integrated = executionGuard("integrationTest", "verifyIntegrationExecution")
    tasks.named("check") { dependsOn(integrated) }
}

tasks.configureEach {
    if (this !is JavaCompile) {
        outputs.doNotCacheIf("Execute service checks on every fresh workspace") { true }
    }
}
