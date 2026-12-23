import com.ncorti.ktfmt.gradle.tasks.KtfmtCheckTask
import com.ncorti.ktfmt.gradle.tasks.KtfmtFormatTask
import java.util.Base64
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktfmt)
    alias(libs.plugins.dokka)
    `java-library`
    `maven-publish`
    signing
    id("liquid-spec")
}

group = "com.m0n5t3r.boss"

version = "0.1.0"

ktfmt { kotlinLangStyle() }

val gradleScripts =
    fileTree(projectDir) {
        include("*.kts", "buildSrc/*.gradle.kts", "buildSrc/src/main/kotlin/**/*.gradle.kts")
    }

tasks.named<KtfmtCheckTask>("ktfmtCheckScripts") { source = gradleScripts }

tasks.named<KtfmtFormatTask>("ktfmtFormatScripts") { source = gradleScripts }

repositories { mavenCentral() }

dependencies { testImplementation(libs.kotlin.test) }

java {
    toolchain { languageVersion = JavaLanguageVersion.of(libs.versions.jvm.get().toInt()) }
    withSourcesJar()
}

val dokkaJavadocJar =
    tasks.register<Jar>("dokkaJavadocJar") {
        description = "Packages the Dokka HTML API documentation in a Javadoc JAR."
        archiveClassifier.set("javadoc")
        from(tasks.dokkaGeneratePublicationHtml.flatMap { it.outputDirectory })
    }

val repositoryUrl = "https://github.com/bossm0n5t3r/liquid-kt"

val centralStaging = layout.buildDirectory.dir("central-staging")
val publicationPath = "${group.toString().replace('.', '/')}/$name/$version"

val mavenPublication =
    publishing.publications.register<MavenPublication>("maven") {
        from(components["java"])
        artifact(dokkaJavadocJar)

        pom {
            name.set("liquid-kt")
            description.set("A JVM library for rendering Liquid templates from Kotlin and Java.")
            url.set(repositoryUrl)
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/license/mit")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("bossm0n5t3r")
                    name.set("bossm0n5t3r")
                    url.set("https://github.com/bossm0n5t3r")
                }
            }
            scm {
                url.set(repositoryUrl)
                connection.set("scm:git:$repositoryUrl.git")
                developerConnection.set("scm:git:ssh://git@github.com/bossm0n5t3r/liquid-kt.git")
            }
        }
    }

publishing.repositories.maven {
    name = "centralStaging"
    url = uri(centralStaging)
}

signing {
    val key = providers.gradleProperty("signingInMemoryKey")
    if (key.isPresent) {
        val keyId = providers.gradleProperty("signingInMemoryKeyId").orNull
        val password = providers.gradleProperty("signingInMemoryKeyPassword").getOrElse("")
        if (keyId == null) {
            useInMemoryPgpKeys(key.get(), password)
        } else {
            useInMemoryPgpKeys(keyId, key.get(), password)
        }
    }
    sign(mavenPublication.get())
}

val cleanCentralStaging =
    tasks.register<Delete>("cleanCentralStaging") {
        description = "Clears the local Maven staging repository before preparing a new bundle."
        delete(centralStaging)
    }

tasks.named("publishMavenPublicationToCentralStagingRepository") { dependsOn(cleanCentralStaging) }

val prepareCentralBundle =
    tasks.register<Zip>("prepareCentralBundle") {
        group = "publishing"
        description = "Packages the signed Maven publication for Central Portal."
        dependsOn("publishMavenPublicationToCentralStagingRepository")
        archiveFileName.set("${project.name}-${project.version}-central.zip")
        destinationDirectory.set(layout.buildDirectory.dir("central-bundle"))
        from(centralStaging) {
            include("$publicationPath/**")
            exclude("**/*.asc.*")
        }
    }

abstract class UploadCentralBundle @Inject constructor(private val execOperations: ExecOperations) :
    DefaultTask() {
    @get:Internal abstract val username: Property<String>
    @get:Internal abstract val password: Property<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val bundle: RegularFileProperty

    @TaskAction
    fun upload() {
        val user = requireNotNull(username.orNull) { "Set mavenCentralUsername." }
        val secret = requireNotNull(password.orNull) { "Set mavenCentralPassword." }
        val token = Base64.getEncoder().encodeToString("$user:$secret".toByteArray())
        execOperations.exec {
            standardInput = "header = \"Authorization: Bearer $token\"\n".byteInputStream()
            commandLine(
                "curl",
                "--disable",
                "--silent",
                "--show-error",
                "--fail-with-body",
                "--config",
                "-",
                "--form",
                "bundle=@${bundle.get().asFile}",
                "https://central.sonatype.com/api/v1/publisher/upload?publishingType=USER_MANAGED",
            )
        }
    }
}

tasks.register<UploadCentralBundle>("publishToMavenCentral") {
    group = "publishing"
    description = "Uploads the signed bundle to Central Portal for manual publishing."
    bundle.set(prepareCentralBundle.flatMap { it.archiveFile })
    username.set(providers.gradleProperty("mavenCentralUsername"))
    password.set(providers.gradleProperty("mavenCentralPassword"))
}

tasks.named<Jar>("jar") { from(files("LICENSE", "THIRD_PARTY_NOTICES")) { into("META-INF") } }

tasks.named<Test>("test") { useJUnitPlatform() }

tasks.register<Exec>("generateUnicode") {
    group = "code generation"
    description = "Regenerates pinned Unicode character properties using uv."
    workingDir(layout.projectDirectory.asFile)
    commandLine("uv", "run", "--no-project", "python", "scripts/generate_unicode.py")
}
