plugins { `kotlin-dsl` }
repositories { mavenCentral(); gradlePluginPortal() }
java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))

dependencies { implementation("org.commonmark:commonmark:0.24.0") }

dependencies { implementation(localGroovy()) }
