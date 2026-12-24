plugins { id("harness.java") }
dependencies {
    implementation(platform(libs.bom))
    implementation(project(":spring-harness-domain"))
    implementation(libs.context)
    implementation(libs.tx)
}
