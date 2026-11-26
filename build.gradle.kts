tasks.register<Sync>("installDist") {
    description = "Builds frontend and backend distributions"
    group = "distribution"
    dependsOn(":frontend:installDist")
    dependsOn(":backend:installDist")

    into(layout.buildDirectory.dir("install"))
    from(project(":backend").layout.buildDirectory.dir("install"))
    from(project(":frontend").layout.buildDirectory.dir("install/browser")) {
        into("frontend")
    }
}
tasks.register("clean") {
    description = "Cleans generated artifacts"
    group = "build"
    dependsOn(":frontend:clean")
    dependsOn(":backend:clean")
    delete(project.rootDir.resolve("build"))
}

tasks.register("lint") {
    group = "verification"
    description = "Checks static code quality for the project"

    dependsOn(":backend:ktlintCheck")
    dependsOn(":frontend:lint")
}

val dockerExecutable =
    if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
        "docker.exe"
    } else {
        "docker"
    }

val composeConfig =
    tasks.register<Exec>("composeConfig") {
        group = "verification"
        description = "Validates the Docker Compose configuration"
        workingDir = project.rootDir
        commandLine(dockerExecutable, "compose", "config", "--quiet")
    }

tasks.register<Exec>("start") {
    group = "application"
    description = "Builds the production artifacts and starts the complete Docker Compose system"
    dependsOn("installDist", composeConfig)
    workingDir = project.rootDir
    commandLine(
        dockerExecutable,
        "compose",
        "up",
        "--detach",
        "--build",
        "--wait",
        "--wait-timeout",
        "180",
    )
}
