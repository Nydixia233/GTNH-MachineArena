plugins {
    java
    id("com.gtnewhorizons.retrofuturagradle") version "2.0.6"
}

group = "cn.aivideo.machinearena"
version = "0.4.1"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(8))
}

minecraft {
    mcVersion.set("1.7.10")
}

repositories {
    mavenCentral()
}

val mods = providers.gradleProperty("modsDir")
    .orElse(providers.environmentVariable("GTNH_MODS"))
    .orElse("mods")

dependencies {
    compileOnly(fileTree(mods.get()) {
        include("gregtech-*.jar", "blockrenderer6343-*.jar", "structurelib-*.jar",
            "gtnhlib-*.jar", "industrialcraft-*.jar", "modularui*.jar", "Waila-*.jar",
            "appliedenergistics2-*.jar")
    })
    compileOnly("it.unimi.dsi:fastutil:8.5.18")
    compileOnly("org.joml:joml:1.10.8") { isTransitive = false }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

val combatTest by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
}

val duelChecks by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Replay combat regressions and check every machine pairing."
    classpath(sourceSets.main.get().output, combatTest.output)
    mainClass.set("cn.aivideo.machinearena.DuelChecks")
}

tasks.check {
    dependsOn(duelChecks)
}
