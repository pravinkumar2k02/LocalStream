import java.util.Properties

plugins {
    java
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

// Optional: set build.root in local.properties to keep build output out of synced folders
val localBuildRoot: String? = rootProject.file("local.properties")
    .takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use { load(it) } }.getProperty("build.root") }

if (localBuildRoot != null) {
    allprojects {
        layout.buildDirectory.set(file("$localBuildRoot/${project.name}"))
    }
}

group = "com.localstream.player"
version = "1.0.0"

repositories {
    mavenCentral()
}

javafx {
    version = "21.0.2"
    modules = listOf("javafx.controls", "javafx.media", "javafx.web")
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("uk.co.caprica:vlcj:4.8.3")
    implementation("uk.co.caprica:vlcj-javafx:1.2.1")
    testImplementation("junit:junit:4.13.2")
}

application {
    mainClass.set("com.localstream.player.LocalStreamApp")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}
