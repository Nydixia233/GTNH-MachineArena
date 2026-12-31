plugins {
    java
    id("com.gtnewhorizons.retrofuturagradle") version "2.0.6"
}
group = "local.qa"
version = "1"
java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(8))
}
minecraft {
    mcVersion.set("1.7.10")
}
repositories { mavenCentral() }
dependencies {
    compileOnly(files("E:/Minecraft Mod/GTNH-MachineArena/build/libs/GTNH-MachineArena-1.0.0-dev.jar"))
}
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
