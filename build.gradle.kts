plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktfmt)
    `java-library`
}

group = "com.m0n5t3r"

version = "0.1.0-SNAPSHOT"

ktfmt { kotlinLangStyle() }

repositories { mavenCentral() }

dependencies { testImplementation(libs.kotlin.test) }

java { toolchain { languageVersion = JavaLanguageVersion.of(libs.versions.jvm.get().toInt()) } }

tasks.named<Test>("test") { useJUnitPlatform() }
