plugins {
    application
}

description = "Outils en ligne de commande : inspection et extraction des donnees Genetic Species"

dependencies {
    implementation(project(":gs-core"))
}

application {
    mainClass.set("fov.gs.cli.Main")
}

tasks.named<JavaExec>("run") {
    enabled = false
}

tasks.register<JavaExec>("cli") {
    group = "application"
    description = "Lance les outils : gradle cli --args=\"extract ../sources/Genetics/GeneticSpecies ../extracted\""
    mainClass.set("fov.gs.cli.Main")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir = rootProject.projectDir
}
