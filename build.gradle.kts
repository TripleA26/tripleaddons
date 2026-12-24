import groovy.json.JsonOutput
import groovy.json.JsonSlurper

plugins {
    id("net.fabricmc.fabric-loom") version "1.19.3"
    kotlin("jvm") version "2.5.0"
}

version = "0.67.1"
group = "dev.triplea.addons"

val modVersion = project.version.toString()

base {
    // Two jars, each for Minecraft 26.2 and 26.3, in build/libs:
    // tripleaddons-<version>.jar (legit) and tripleaddons-cheater-<version>.jar, which adds src/cheater
    archivesName.set("tripleaddons")
}

tasks.jar {
    into("META-INF") {
        from("LICENSE", "THIRD_PARTY_NOTICES.md")
        from("licenses") { into("licenses") }
    }
    // Remove the jars of older versions so build/libs always holds only the current ones.
    doFirst {
        layout.buildDirectory.dir("libs").get().asFile.listFiles()
            ?.filter { it.isFile && it.name.startsWith("tripleaddons-") && it.extension == "jar" && !it.name.endsWith("-$modVersion.jar") }
            ?.forEach { it.delete() }
    }
}

/** What only the cheater jar has. The legit code can't see it: see Edition.kt. */
val cheater: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
}

// Compiled against 26.2 (the code that differs in 26.3 is resolved at runtime, see TracerRenderTypes
// and MixinLevelRenderer), so the same jar loads on 26.2 and 26.3.
dependencies {
    minecraft("com.mojang:minecraft:26.2")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.161.0+26.2")
    implementation("net.fabricmc:fabric-language-kotlin:1.14.4+kotlin.2.5.0")
    testImplementation(kotlin("test"))
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

kotlin {
    jvmToolchain(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

tasks.processResources {
    inputs.property("version", modVersion)
    filesMatching("fabric.mod.json") {
        expand("version" to modVersion)
    }
}

/** The fabric.mod.json of the cheater jar: the legit one with its own name and the entrypoint of src/cheater. */
val cheaterModJson by tasks.registering {
    val legit = tasks.processResources.map { it.destinationDir.resolve("fabric.mod.json") }
    val out = layout.buildDirectory.file("cheater/fabric.mod.json")
    inputs.file(legit)
    outputs.file(out)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val json = JsonSlurper().parse(legit.get()) as MutableMap<String, Any>
        json["name"] = "TripleAddons Cheater"
        json["description"] = "TripleAddons with mobs through walls and the full map. Hypixel can ban you for using it."
        @Suppress("UNCHECKED_CAST")
        (json["entrypoints"] as MutableMap<String, Any>)["tripleaddons:extras"] =
            listOf(mapOf("adapter" to "kotlin", "value" to "dev.triplea.addons.cheater.CheaterExtras"))
        out.get().asFile.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(json)))
    }
}

val cheaterJar by tasks.registering(Jar::class) {
    archiveBaseName.set("tripleaddons-cheater")
    // From the finished legit jar, so its manifest and everything else is the same
    val legit = tasks.jar.flatMap { it.archiveFile }
    from(zipTree(legit)) { exclude("fabric.mod.json", "META-INF/MANIFEST.MF") }
    manifest.from(legit.map { zipTree(it).matching { include("META-INF/MANIFEST.MF") }.singleFile })
    from(cheater.output)
    from(cheaterModJson)
}

tasks.assemble {
    dependsOn(cheaterJar)
}

tasks.test {
    useJUnitPlatform()
}
