// Parley alone, built for every Minecraft version in stonecutter.properties.toml (Stonecutter: one source tree,
// version blocks in comments), against Pane's builds of each in the local Maven repository: first
// cd ../pane && ./gradlew publishToMavenLocal. skyblocknet-economy takes Parley in as its ':parley' project from
// ../parley with build.gradle, the version checked in (vcsVersion); it doesn't read this file.
pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        maven("https://maven.kikugie.dev/releases")
        gradlePluginPortal()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version providers.gradleProperty("kotlin_version").get()
        id("fabric-loom") version providers.gradleProperty("loom_version").get()
    }
}

plugins {
    id("dev.kikugie.stonecutter") version "0.10.1"
    // fabric-loom-remap and Mojang's mappings before 26.1, fabric-loom on the unobfuscated game from 26.1
    id("dev.kikugie.loom-back-compat") version "0.4.4"
}

stonecutter {
    create(rootProject) {
        for (v in listOf("1.19.2", "1.20.1", "1.21.1", "1.21.11", "26.4.1")) version(v).buildscript("build.mc.gradle.kts")
        // the version in src/: what build.gradle builds when another build takes Parley in
        vcsVersion = "1.20.1"
    }
}

rootProject.name = "parley"

// skyblock.net's chat, a mod of its own (the same project name in skyblocknet-economy): the preset and its tests,
// built with the 1.20.1 Parley
include("parley-skyblock")
project(":parley-skyblock").projectDir = file("skyblock")
