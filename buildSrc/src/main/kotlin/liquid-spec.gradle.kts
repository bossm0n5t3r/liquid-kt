plugins { java }

// Resolve extensions and the version catalog from the consuming project.
val sourceSets = extensions.getByType<SourceSetContainer>()
val java = extensions.getByType<JavaPluginExtension>()
val javaToolchains = extensions.getByType<JavaToolchainService>()
val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

// This bridge is deliberately excluded from the published library and unit-test runtime.
val liquidSpec = sourceSets.create("liquidSpec")

liquidSpec.compileClasspath += sourceSets.getByName("main").output

liquidSpec.runtimeClasspath += sourceSets.getByName("main").output

configurations[liquidSpec.implementationConfigurationName].extendsFrom(
    configurations.getByName("implementation")
)

configurations[liquidSpec.runtimeOnlyConfigurationName].extendsFrom(
    configurations.getByName("runtimeOnly")
)

dependencies {
    add(
        liquidSpec.implementationConfigurationName,
        libs.findLibrary("kotlinx-serialization-json").get(),
    )
}

abstract class InstallLiquidSpec @Inject constructor(private val execOperations: ExecOperations) :
    DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val gemfile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val lockfile: RegularFileProperty

    @TaskAction
    fun install() {
        val directory = gemfile.get().asFile.parentFile
        execOperations.exec {
            workingDir(directory)
            commandLine("bundle", "config", "set", "--local", "path", "vendor/bundle")
        }
        execOperations.exec {
            workingDir(directory)
            commandLine("bundle", "install")
        }
    }
}

tasks.register<InstallLiquidSpec>("liquidSpecInstall") {
    group = "build setup"
    description = "Configures local Bundler storage and installs the locked Liquid spec runner."
    gemfile.set(layout.projectDirectory.file("conformance/Gemfile"))
    lockfile.set(layout.projectDirectory.file("conformance/Gemfile.lock"))
}

abstract class RunLiquidSpec @Inject constructor(private val execOperations: ExecOperations) :
    DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val gemfile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val runner: RegularFileProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val bridgeFiles: ConfigurableFileCollection

    @get:Optional
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val gate: RegularFileProperty

    @get:Classpath abstract val serverClasspath: ConfigurableFileCollection
    @get:Input abstract val suite: Property<String>
    @get:Internal abstract val javaExecutable: Property<String>
    @get:OutputFile abstract val report: RegularFileProperty

    @TaskAction
    fun runSuite() {
        val reportFile = report.get().asFile
        execOperations.exec {
            workingDir(gemfile.get().asFile.parentFile)
            commandLine(
                "bundle",
                "exec",
                "--gemfile",
                gemfile.get().asFile.absolutePath,
                "ruby",
                runner.get().asFile.absolutePath,
                "--java",
                javaExecutable.get(),
                "--classpath",
                serverClasspath.asPath,
                "--report",
                reportFile.absolutePath,
                "--suite",
                suite.get(),
            )
            gate.orNull?.let { args("--gate", it.asFile.absolutePath) }
            environment("LIQUID_SPEC_REPORTS", reportFile.parentFile.absolutePath)
        }
    }
}

val liquidSpecParserErrorsTest =
    tasks.register<RunLiquidSpec>("liquidSpecParserErrorsTest") {
        group = "verification"
        description = "Runs the required upstream parser error specs."
        gate.set(layout.projectDirectory.file("conformance/required-parser-errors.txt"))
        suite.set("parser_errors")
        report.set(layout.buildDirectory.file("reports/liquid-spec/required-parser-errors.json"))
    }

tasks.register<RunLiquidSpec>("liquidSpecTest") {
    group = "verification"
    description =
        "Runs the required, explicitly selected upstream Liquid compatibility specs, " +
            "including the required parser error specs."
    gate.set(layout.projectDirectory.file("conformance/required-specs.txt"))
    suite.set("all")
    report.set(layout.buildDirectory.file("reports/liquid-spec/required.json"))
    dependsOn(liquidSpecParserErrorsTest)
}

tasks.register<RunLiquidSpec>("liquidSpecReport") {
    group = "verification"
    description =
        "Records broader Liquid compatibility; spec failures do not fail this report-only task."
    suite.set(providers.gradleProperty("liquidSpecSuite").orElse("basics"))
    report.set(layout.buildDirectory.file("reports/liquid-spec/full.json"))
}

tasks.withType<RunLiquidSpec>().configureEach {
    dependsOn(tasks.named(liquidSpec.classesTaskName))
    gemfile.set(layout.projectDirectory.file("conformance/Gemfile"))
    runner.set(layout.projectDirectory.file("conformance/run.rb"))
    bridgeFiles.from(
        layout.projectDirectory.file("conformance/Gemfile.lock"),
        layout.projectDirectory.file("conformance/adapter.rb"),
    )
    serverClasspath.from(liquidSpec.runtimeClasspath)
    javaExecutable.set(
        javaToolchains.launcherFor(java.toolchain).map { it.executablePath.asFile.absolutePath }
    )
    outputs.upToDateWhen { false }
}
