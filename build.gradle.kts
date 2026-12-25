import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.10"
    id("org.jetbrains.intellij.platform") version "2.18.1"
}

// CI derives PLUGIN_VERSION from the release-* tag it was triggered by, so the tag and the built
// artifact can never disagree. Local builds see no such variable and fall back to gradle.properties.
val pluginVersion = providers.environmentVariable("PLUGIN_VERSION")
    .orElse(providers.gradleProperty("pluginVersion"))

group = providers.gradleProperty("pluginGroup").get()
version = pluginVersion.get()

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        // IntelliJ IDEA rather than PhpStorm: nothing here needs a PHP-specific API, so building
        // against IDEA keeps the plugin installable in every JetBrains IDE.
        // The Community (IC) artifact is no longer published since 2025.3 — the unified
        // IntelliJ IDEA distribution replaces it.
        intellijIdea(providers.gradleProperty("platformVersion"))

        // Compile-time only. The runtime dependency is declared optional in plugin.xml, so an IDE
        // with the terminal plugin disabled still loads this one; this line merely puts
        // TerminalToolWindowManager within reach of the sender. The TerminalWidget interface it
        // returns lives in the platform, not here.
        bundledPlugin("org.jetbrains.plugins.terminal")
        // No testFramework() on purpose: the discovery layer is plain JVM code and its tests need no
        // IDE fixture. Pulling in the platform test framework would register its own JUnit 5
        // LauncherSessionListener, which fails to instantiate outside a real IDE test run.
    }

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

intellijPlatform {
    pluginConfiguration {
        name = providers.gradleProperty("pluginName")
        version = pluginVersion

        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
    }

    // Binary compatibility check against both ends of the supported range. Listed explicitly rather
    // than through recommended(): untilBuild is deliberately open-ended, so recommended() would fan
    // out across every release the range admits and download each one.
    pluginVerification {
        ides {
            providers.gradleProperty("verifierPlatformVersions").get()
                .split(",")
                .map { it.trim() }
                .forEach { create(IntelliJPlatformType.IntellijIdea, it) }
        }
    }

    // Only CI ever holds the Marketplace token. Without it `publishPlugin` is silently SKIPPED
    // rather than failing, so the workflow asserts the secret is set before invoking the task.
    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
        // Kotlin's default `-jvm-default=enable` copies a delegating override of *every* interface
        // default member into the implementing class. For ToolWindowFactory that means synthetic
        // overrides of isApplicable/isDoNotActivateOnStart/anchor/icon/manage, which the Marketplace
        // verifier then reports as deprecated and experimental API usage even though no source calls
        // them. Nothing here publishes a Kotlin interface for outside consumers, so the binary
        // compatibility those bridges buy is worthless.
        jvmDefault = JvmDefaultMode.NO_COMPATIBILITY
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.test {
    useJUnitPlatform()
}
