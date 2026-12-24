plugins { id("harness.java") }
dependencies {
    implementation(project(":spring-harness-application"))
    implementation(platform(libs.bom))
    implementation(libs.context)
    implementation("org.springframework:spring-jdbc")
}
