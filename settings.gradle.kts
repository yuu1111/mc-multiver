rootProject.name = "mc-multiver"
include(":packages:plugin", ":packages:e2e")

gradle.projectsLoaded {
    val output = rootProject.layout.buildDirectory
    rootProject.subprojects.forEach { project ->
        project.layout.buildDirectory.set(output.dir(project.path.removePrefix(":").replace(':', '/')))
    }
}
