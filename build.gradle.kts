plugins {
    java
    id("com.gtnewhorizons.retrofuturagradle") version "2.0.6"
}

group = "cn.aivideo.machinearena"
version = "2.2.0-lab.1"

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
    .orElse("E:/Minecraft Mod/GTNH-Stargate/work/runtime/GT New Horizons 2.9.3/.minecraft/mods")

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

tasks.processResources {
    inputs.property("arenaVersion", project.version)
    filteringCharset = "UTF-8"
    filesMatching("mcmod.info") {
        expand("version" to project.version)
    }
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

tasks.register<JavaExec>("balanceAudit") {
    group = "verification"
    description = "Export match statistics per ordered pair and ruleset to stdout."
    classpath(sourceSets.main.get().output, combatTest.output)
    mainClass.set("cn.aivideo.machinearena.BalanceAudit")
    args(providers.gradleProperty("rules").getOrElse("TACTICAL"), providers.gradleProperty("seeds").getOrElse("500"))
    maxHeapSize = "384m"
    jvmArgs("-XX:ActiveProcessorCount=5")
}

tasks.register<JavaExec>("scenarioChecks") {
    group = "verification"
    description = "Run all lab scenarios or a comma-separated subset supplied with -Pscenes."
    classpath(sourceSets.main.get().output, combatTest.output)
    mainClass.set("cn.aivideo.machinearena.ScenarioChecks")
    val selection = providers.gradleProperty("scenes").orNull
    if (selection != null) args(selection.split(","))
}

tasks.check {
    dependsOn("scenarioChecks")
}
