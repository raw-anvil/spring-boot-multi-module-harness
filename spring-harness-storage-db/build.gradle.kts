plugins { id("harness.java") }
dependencies {
    implementation(platform(libs.bom))
    implementation(project(":spring-harness-application"))
    implementation(project(":spring-harness-domain"))
    implementation(libs.jpa)
    runtimeOnly(libs.flyway)
    runtimeOnly(libs.mysql.flyway)
    runtimeOnly(libs.mysql.driver)
}
