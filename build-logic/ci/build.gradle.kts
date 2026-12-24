plugins { java }

java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))
sourceSets.main {
    java.srcDir("../src/main/java")
    java.include("harness/ci/**", "harness/ops/**")
}
dependencies {
    implementation(localGroovy())
    implementation(gradleApi())
}

val home = gradle.gradleUserHomeDir
val installation = requireNotNull(gradle.gradleHomeDir)
val suite = providers.gradleProperty("suite").orElse("")
val lane = providers.gradleProperty("lane").orElse("")
for (task in listOf("exampleCi", "harnessTest", "regressionTest")) {
    tasks.register<JavaExec>(task) {
        workingDir = projectDir.parentFile.parentFile
        classpath = sourceSets.main.get().runtimeClasspath
        mainClass.set("harness.ci.Verify")
        args(task, suite.get(), lane.get(), home, installation)
    }
}
