import com.github.gradle.node.npm.task.NpmTask

plugins {
    id("com.github.node-gradle.node") version "7.1.0"
}

apply(plugin = "idea")

node {
    download = true
    version = "24.19.0"
    npmVersion = "11.19.0"
    npmInstallCommand = "ci"
}

val frontendDirectory = layout.projectDirectory
val angularBrowserOutput = frontendDirectory.dir("dist/frontend/browser")

tasks.register<NpmTask>("build") {
    group = "build"
    description = "Builds the Angular production application"
    dependsOn("npmSetup", "npmInstall")
    args.set(listOf("run", "build"))
    workingDir.set(frontendDirectory.asFile)
}

tasks.register<Sync>("installDist") {
    group = "distribution"
    description = "Installs only the compiled Angular browser files"
    dependsOn("build")
    from(angularBrowserOutput)
    into(layout.buildDirectory.dir("install/browser"))
}

tasks.register<NpmTask>("lint") {
    group = "verification"
    description = "Runs Angular ESLint"
    dependsOn("npmSetup", "npmInstall")
    args.set(listOf("run", "lint"))
    workingDir.set(frontendDirectory.asFile)
}

tasks.register<NpmTask>("test") {
    group = "verification"
    description = "Runs the Angular unit tests"
    dependsOn("npmSetup", "npmInstall")
    args.set(listOf("test"))
    workingDir.set(frontendDirectory.asFile)
}

tasks.register<Delete>("clean") {
    delete(frontendDirectory.dir(".angular"))
    delete(frontendDirectory.dir(".gradle"))
    delete(frontendDirectory.dir("build"))
    delete(frontendDirectory.dir("dist"))
    delete(frontendDirectory.dir("node_modules"))
}
