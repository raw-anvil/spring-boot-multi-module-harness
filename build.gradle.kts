plugins {
    base
    id("harness.java") apply false
}

val docsCheck = tasks.register("docsCheck") {
    val sources = subprojects.map { it.fileTree("src") { include("*/java/**/*.java") } }
    doLast { harness.DocumentRules.verify(projectDir, sources.flatMap { it.files }.toSet()) }
}

val fastCheck = tasks.register("fastCheck") {
    dependsOn(docsCheck)
    dependsOn(subprojects.map { "${it.path}:fastCheck" })
}
tasks.check { dependsOn(fastCheck, subprojects.map { "${it.path}:check" }) }

val modulesCheck = tasks.register("modulesCheck") {
    doLast {
        val prefix = "spring-harness-"
        val extensions = harness.ExtensionLayout.PACKAGES.keys.sorted()
        val allowed = mapOf(
            "api" to setOf("application"),
            "application" to setOf("domain"),
            "domain" to emptySet(),
            "storage-db" to setOf("domain", "application")
        ) + extensions.associateWith { setOf("application") }
        check(subprojects.map { it.name }.toSet() == allowed.keys.map { prefix + it }.toSet()) {
            "Keep only the declared harness modules: ${allowed.keys}"
        }
        subprojects.forEach { module ->
            val role = module.name.removePrefix(prefix)
            check(module.projectDir == file(module.name) && module.plugins.hasPlugin("harness.java")) {
                "Use a flat module with harness.java: ${module.name}"
            }
            val compile = module.configurations.getByName("compileClasspath")
            val projects = compile.incoming.resolutionResult.allComponents.mapNotNull {
                (it.id as? org.gradle.api.artifacts.component.ProjectComponentIdentifier)?.projectPath
            }.filter { it != module.path }.toSet()
            check(projects == allowed.getValue(role).map { ":$prefix$it" }.toSet()) {
                "$role: use only ${allowed[role]} on the compile path. Keep storage-db runtimeOnly in API."
            }
            val runtime = module.configurations["runtimeOnly"].dependencies
                .filterIsInstance<org.gradle.api.artifacts.ProjectDependency>().map { it.path }
            val expected = if (role == "api") {
                listOf(":spring-harness-storage-db") + extensions.map { ":$prefix$it" }
            } else emptyList()
            check(runtime.sorted() == expected.sorted()) { "Runtime boundary: $role must declare only $expected" }
            val effective = module.configurations["runtimeClasspath"].incoming.resolutionResult.allComponents
                .mapNotNull { (it.id as? org.gradle.api.artifacts.component.ProjectComponentIdentifier)?.projectPath }
                .filter { it != module.path }.toSet()
            val graph = when (role) {
                "api" -> setOf("application", "domain", "storage-db") + extensions
                in extensions -> setOf("application", "domain")
                else -> allowed.getValue(role)
            }
            check(effective == graph.map { ":$prefix$it" }.toSet()) {
                "Runtime boundary: unexpected runtime projects for $role: $effective"
            }
            if (role == "domain") {
                check(compile.allDependencies.isEmpty() && module.configurations["runtimeClasspath"].allDependencies.isEmpty()) {
                    "Keep domain pure Java. Remove external dependencies."
                }
            }
            if (role == "api") {
                check(module.configurations["runtimeOnly"].dependencies.any { it.name == prefix + "storage-db" }) {
                    "Declare storage-db as runtimeOnly."
                }
            }
        }
    }
}
fastCheck.configure { dependsOn(modulesCheck) }

val workspace = harness.ops.Workspace(projectDir.toPath())
val lane = providers.gradleProperty("lane").orElse("")
val userHome = gradle.gradleUserHomeDir.toPath()
val installation = requireNotNull(gradle.gradleHomeDir).toPath()
tasks.register("regressionTest") {
    doLast { harness.ops.Regression(workspace, userHome, installation).run(lane.get()) }
}

val baseCommit = providers.gradleProperty("baseCommit").orElse("")
tasks.register("catalogCheck") {
    doLast { harness.ops.Catalog(workspace, baseCommit.get()) }
}
fastCheck.configure { dependsOn("catalogCheck") }
tasks.register("prCheck") {
    doLast { harness.ops.Agent.ci(workspace, baseCommit.get()) }
}

tasks.register("agentCheck") {
    val agent = harness.ops.Agent(workspace, providers.gradleProperty("stop").isPresent)
    if (agent.task().isNotEmpty()) {
        dependsOn(agent.task())
        if (agent.includeExample()) dependsOn("exampleFastCheck")
        logging.addStandardOutputListener(agent::capture)
        logging.addStandardErrorListener(agent::capture)
        gradle.buildFinished { agent.finish(failure) }
        doLast {
            if (agent.warned()) throw GradleException("Review domain changes")
        }
    }
}

tasks.register("verifyApp") {
    dependsOn(":spring-harness-api:bootJar")
    doLast { harness.ops.Smoke(workspace).run() }
}
mapOf("exampleCi" to "check verifyApp", "exampleCheck" to "check", "exampleVerify" to "verifyApp", "exampleRun" to "run").forEach { (name, action) ->
    tasks.register(name) { doLast { workspace.example(action) } }
}

val projectName = providers.gradleProperty("projectName").orElse("")
val basePackage = providers.gradleProperty("basePackage").orElse("")
tasks.register("initProject") {
    doLast { harness.ops.Initialize.run(workspace, projectName.get(), basePackage.get()) }
}

val suite = providers.gradleProperty("suite").orElse("")
tasks.register("harnessTest") {
    doLast { harness.ops.HarnessTest.run(workspace, suite.get()) }
}
tasks.register("exampleFastCheck") {
    doLast { workspace.example("fastCheck") }
}

val benchmarkInput = providers.gradleProperty("benchmarkInput").orElse("")
tasks.register("agentBenchmark") {
    doLast { harness.ops.Benchmark.run(workspace, benchmarkInput.get()) }
}

tasks.register("exampleTestProof") {
    doLast { harness.ops.ExampleProof.run(workspace) }
}
