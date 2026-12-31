plugins {
    id("fabric-loom") version "1.17.19"
    `java-library`
}

loom {
    accessWidenerPath.set(file("src/main/resources/sb-additions.accesswidener"))
}

version = "3.0.0"
group = "com.example"

base { archivesName.set("SB-Utilities") }

repositories {
    maven("https://maven.fabricmc.net")
    maven("https://maven.terraformersmc.com/releases")
    maven("https://maven.shedaniel.me/")
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:26.2")
    // Neither Yarn nor Mojang's own client_mappings/server_mappings are published for the 26.x
    // version line yet — Loom's officialMojangMappings() has nothing to find, and even mirroring
    // Skyblocker/Fabric API's own "omit mappings() entirely" build setup still throws
    // "Configuration 'mappings' has no dependencies" here (see SSBUX's sibling 26.2-port branch for
    // the full investigation) — there's a missing piece not visible in their public repos. Kept as
    // the closest-known-working config for whenever that gets resolved; this project's own source
    // hasn't been touched for 26.2 at all yet either.
    implementation("net.fabricmc:fabric-loader:0.19.3")
    implementation("net.fabricmc.fabric-api:fabric-api:0.156.0+26.2")
    compileOnly("com.terraformersmc:modmenu:20.0.1")
    compileOnly("me.shedaniel.cloth:cloth-config-fabric:26.2.155")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release.set(25)
    options.compilerArgs.add("-Xmaxerrs")
    options.compilerArgs.add("10000")
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}
