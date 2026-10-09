import com.ncorti.ktfmt.gradle.tasks.KtfmtCheckTask
import com.ncorti.ktfmt.gradle.tasks.KtfmtFormatTask

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktfmt)
    `java-library`
    id("liquid-spec")
}

group = "com.m0n5t3r"

version = "0.1.0-SNAPSHOT"

ktfmt { kotlinLangStyle() }

val gradleScripts =
    fileTree(projectDir) {
        include("*.kts", "buildSrc/*.gradle.kts", "buildSrc/src/main/kotlin/**/*.gradle.kts")
    }

tasks.named<KtfmtCheckTask>("ktfmtCheckScripts") { source = gradleScripts }

tasks.named<KtfmtFormatTask>("ktfmtFormatScripts") { source = gradleScripts }

repositories { mavenCentral() }

dependencies { testImplementation(libs.kotlin.test) }

java { toolchain { languageVersion = JavaLanguageVersion.of(libs.versions.jvm.get().toInt()) } }

tasks.named<Test>("test") { useJUnitPlatform() }

tasks.register<Exec>("generateUnicode") {
    group = "code generation"
    description = "Regenerates pinned Unicode character properties using uv."
    workingDir(layout.projectDirectory.asFile)
    commandLine("uv", "run", "--no-project", "python", "scripts/generate_unicode.py")
}
