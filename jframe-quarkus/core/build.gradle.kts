description = "JFrame Quarkus Core - JAX-RS filters, exception mappers, and CDI utilities for Quarkus"

// Real HTTP tests on Quarkus REST. Separate from `test`, whose RESTEasy Classic clashes with it.
val integrationTest = sourceSets.create("integrationTest")

val quarkusRuntime = configurations.create("quarkusRuntime") {
    isCanBeConsumed = false
    attributes { attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME)) }
}
val quarkusDeployment = configurations.create("quarkusDeployment") {
    isCanBeConsumed = false
    extendsFrom(quarkusRuntime)
    attributes { attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME)) }
}

dependencies {
    api(project(":jframe-core"))

    // Quarkus APIs — compileOnly (provided by consumer's Quarkus runtime)
    compileOnly(libs.jakarta.wsrs.api)
    compileOnly(libs.jakarta.validation.api)
    compileOnly(libs.jackson.databind)
    compileOnly(libs.slf4j.api)
    compileOnly(libs.smallrye.config.core)
    compileOnly(libs.smallrye.openapi.core)
    compileOnly(libs.quarkus.smallrye.openapi)
    compileOnly(libs.quarkus.arc)
    compileOnly(libs.quarkus.core)

    // Test dependencies
    testImplementation(libs.jackson.databind)
    testImplementation(libs.jakarta.wsrs.api)
    testImplementation(libs.jakarta.validation.api)
    testImplementation(libs.quarkus.arc)
    testImplementation(libs.quarkus.smallrye.openapi)
    testImplementation(libs.quarkus.core)
    testImplementation(libs.smallrye.openapi.jaxrs)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.hamcrest)
    testImplementation(libs.mockito.core)
    testImplementation(libs.mockito.junit.jupiter)
    testImplementation(libs.logback.classic)
    testImplementation(libs.resteasy.core)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(testFixtures(project(":jframe-core")))

    // HTTP test dependencies
    quarkusRuntime(project(path))
    quarkusRuntime(libs.quarkus.rest.jackson)
    quarkusRuntime(libs.quarkus.junit.internal)
    quarkusRuntime(libs.jakarta.validation.api)
    quarkusRuntime(libs.smallrye.openapi.core)
    quarkusDeployment(libs.quarkus.rest.jackson.deployment)
    quarkusDeployment(libs.quarkus.arc.deployment)
    "integrationTestImplementation"(project(path))
    "integrationTestImplementation"(libs.quarkus.rest.jackson)
    "integrationTestImplementation"(libs.quarkus.junit.internal)
    "integrationTestRuntimeOnly"(libs.quarkus.rest.jackson.deployment)
    "integrationTestRuntimeOnly"(libs.junit.platform.launcher)
}

// Vert.x and MicroProfile Config class files refer to annotations that are not on the classpath.
listOf(sourceSets.main.get(), integrationTest).forEach {
    tasks.named<JavaCompile>(it.compileJavaTaskName) { options.compilerArgs.add("-Xlint:-classfile") }
}

/** Writes one `scope|group|artifact|version|path` line per module, replacing the Quarkus plugin's application model. */
val quarkusTestModel = tasks.register("quarkusTestModel") {
    val runtime = quarkusRuntime.incoming.artifacts
    val deployment = quarkusDeployment.incoming.artifacts
    val output = layout.buildDirectory.file("quarkus-test-model.txt")
    inputs.files(runtime.artifactFiles, deployment.artifactFiles)
    outputs.file(output)
    val moduleGroup = project.group.toString()
    val moduleVersion = project.version.toString()
    doLast {
        fun lines(scope: String, artifacts: ArtifactCollection) = artifacts.filter { it.file.extension == "jar" }.map {
            val coordinates = when (val id = it.id.componentIdentifier) {
                is ModuleComponentIdentifier -> "${id.group}|${id.module}|${id.version}"
                is ProjectComponentIdentifier -> "$moduleGroup|${id.projectName}|$moduleVersion"
                else -> error("Unexpected component $id")
            }
            "$scope|$coordinates|${it.file}"
        }
        output.get().asFile.writeText((lines("runtime", runtime) + lines("deployment", deployment)).joinToString("\n"))
    }
}

val integrationTestTask = tasks.register<Test>("integrationTest") {
    group = "verification"
    description = "Runs the filters inside a real Quarkus REST server."
    dependsOn(quarkusTestModel)
    testClassesDirs = integrationTest.output.classesDirs
    classpath = integrationTest.runtimeClasspath
    systemProperty("jframe.quarkus-test-model", quarkusTestModel.get().outputs.files.singleFile.path)
    // Normally supplied by the Quarkus platform BOM; only has to be present.
    systemProperty("platform.quarkus.native.builder-image", "unused")
    systemProperty("java.util.logging.manager", "org.jboss.logmanager.LogManager")
}

tasks.named("check") { dependsOn(integrationTestTask) }
