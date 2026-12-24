plugins {
    id("harness.java")
    alias(libs.plugins.boot)
}
dependencies {
    implementation(platform(libs.bom))
    implementation(project(":spring-harness-application"))
    implementation(libs.web)
    implementation(libs.validation)
    runtimeOnly(project(":spring-harness-storage-db"))
    testImplementation(libs.archunit)
}
val integration = sourceSets.create("integrationTest")
dependencies {
    add(integration.implementationConfigurationName, sourceSets.main.get().output)
    add(integration.implementationConfigurationName, platform(libs.bom))
    add(integration.implementationConfigurationName, libs.boot.test)
    add(integration.implementationConfigurationName, libs.containers)
    add(integration.compileOnlyConfigurationName, "org.hibernate.orm:hibernate-core")
    add(integration.runtimeOnlyConfigurationName, "org.junit.platform:junit-platform-launcher")
}
configurations[integration.implementationConfigurationName].extendsFrom(configurations.implementation.get())
configurations[integration.runtimeOnlyConfigurationName].extendsFrom(configurations.runtimeOnly.get())
val integrationTest = tasks.register<Test>("integrationTest") {
    testClassesDirs = integration.output.classesDirs
    classpath = integration.runtimeClasspath
    shouldRunAfter("test")
}
tasks.check { dependsOn(integrationTest) }
tasks.bootJar { archiveFileName.set("harness.jar") }

integrationTest.configure {
    val orb = file(System.getProperty("user.home") + "/.orbstack/run/docker.sock")
    if (System.getenv("DOCKER_HOST") == null && !file("/var/run/docker.sock").exists() && orb.exists()) {
        environment("DOCKER_HOST", "unix://$orb")
        environment("TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE", "/var/run/docker.sock")
    }
}

tasks.register("writeLauncher") {
    val java = javaToolchains.launcherFor(java.toolchain)
    val target = layout.buildDirectory.file("verify/java")
    doLast {
        target.get().asFile.apply {
            parentFile.mkdirs()
            writeText(java.get().executablePath.asFile.absolutePath)
        }
    }
}
