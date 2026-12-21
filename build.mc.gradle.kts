// Parley for one Minecraft version (versions/<version>/), from the shared src/, with Pane's build of the same
// version. build.gradle is the same for the version checked in, as skyblocknet-economy takes Parley in.
plugins {
    id("dev.kikugie.loom-back-compat")
    id("org.jetbrains.kotlin.jvm")
}

version = "${sc.properties["mod.version"]}+${sc.current.version}"
group = "dev.parley"
base.archivesName = "parley"

/** The Java the game version runs on, and so the bytecode its jar may have. */
val java: Int = when {
    sc.current.parsed >= "26.1" -> 25
    sc.current.parsed >= "1.20.5" -> 21
    else -> 17
}

repositories {
    mavenLocal {
        content { includeGroup("dev.pane") }
    }
    maven("https://maven.terraformersmc.com/releases/") {
        content { includeGroup("com.terraformersmc") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    loomx.applyMojangMappings()
    modImplementation("net.fabricmc:fabric-loader:${sc.properties["deps.fabric_loader"]}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")
    modImplementation("net.fabricmc:fabric-language-kotlin:${sc.properties["deps.fabric_kotlin"]}")

    val pane = "dev.pane:pane:${sc.properties["deps.pane"]}+${sc.current.version}"
    modImplementation(pane)
    include(pane)

    // DM history, per account
    include(implementation("org.xerial:sqlite-jdbc:3.46.1.3")!!)

    // user scripts (the .js files of config/parley/scripts/), without Java access: see dev.parley.script
    include(implementation("org.mozilla:rhino:1.7.15")!!)

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    // its settings screen in Mod Menu's list, optional
    modCompileOnly("com.terraformersmc:modmenu:${sc.properties["deps.modmenu"]}")
}

tasks.processResources {
    val props = mapOf("version" to project.version.toString(), "minecraft" to sc.properties["mod.mc_compat"], "java" to ">=$java")
    inputs.properties(props)
    filesMatching("fabric.mod.json") { expand(props) }
    filesMatching("parley.mixins.json") { expand("java" to "JAVA_$java") }
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}
tasks.withType<JavaCompile>().configureEach { options.release = java }
kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(java.toString())
        freeCompilerArgs.add("-Xjdk-release=$java")
    }
}

tasks.test { useJUnitPlatform() }
