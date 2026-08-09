plugins {
    id("net.fabricmc.fabric-loom") version "1.17.19"
    `java-library`
}

loom {
    accessWidenerPath.set(file("src/main/resources/sb-additions.accesswidener"))
}

version = "2.0.0"
group = "com.example"

base { archivesName.set("SB-Utilities") }

repositories {
    maven("https://maven.fabricmc.net")
    maven("https://maven.terraformersmc.com/releases")
    maven("https://maven.shedaniel.me/")
}

dependencies {
    // Minecraft 26.1 ships unobfuscated — no more intermediary/Yarn mapping layer, so there's no
    // mappings() dependency at all, and mod dependencies are plain implementation/compileOnly
    // instead of modImplementation/modCompileOnly (those existed specifically to remap between
    // mapping namespaces, which no longer applies).
    minecraft("com.mojang:minecraft:26.1")
    implementation("net.fabricmc:fabric-loader:0.19.3")
    implementation("net.fabricmc.fabric-api:fabric-api:0.145.1+26.1")
    compileOnly("com.terraformersmc:modmenu:18.0.0")
    compileOnly("me.shedaniel.cloth:cloth-config-fabric:26.1.154")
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
