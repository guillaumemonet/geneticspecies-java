plugins {
    application
}

description = "Moteur jMonkeyEngine : niveaux Genetic Species decodes a la volee depuis les fichiers d'origine"

val jmeVersion = "3.9.0-stable"

dependencies {
    implementation(project(":gs-core"))
    // logo du studio, recherche, import et telechargement des fichiers du jeu
    implementation("fr.eloane.kit:kit-launcher-desktop:0.2.1")
    implementation("org.jmonkeyengine:jme3-core:$jmeVersion")
    implementation("org.jmonkeyengine:jme3-desktop:$jmeVersion")
    implementation("org.jmonkeyengine:jme3-lwjgl3:$jmeVersion")
    implementation("org.jmonkeyengine:jme3-effects:$jmeVersion") // FilterPostProcessor
    implementation("org.jmonkeyengine:jme3-jbullet:$jmeVersion") // physique (Bullet en Java pur)
}

application {
    mainClass.set("fov.gs.jme.Main")
}

// config_adf.json (racine du depot) : fichiers attendus et archives Aminet, lu par le lanceur du kit
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("config_adf.json"))
}

// gradle run                        -> niveau 01 (depuis la racine du projet)
// gradle run --args="38"            -> niveau 38
// gradle run -Dgs.shot=../shot.png  -> capture d'ecran apres quelques images puis sortie
// « play » fait la meme chose que « run ».
fun JavaExec.configureGame() {
    group = "application"
    description = "Lance un niveau : gradle run --args=\"01\""
    mainClass.set("fov.gs.jme.Main")
    classpath = sourceSets["main"].runtimeClasspath
    // les donnees se trouvent a cote du projet, pas sous gs-jme/
    workingDir = rootProject.projectDir
    doFirst {
        System.getProperties().forEach { k, v ->
            val key = k.toString()
            if (key.startsWith("gs.") || key == "port.adf.dir") systemProperty(key, v.toString())
        }
    }
}

tasks.named<JavaExec>("run") { configureGame() }
tasks.register<JavaExec>("play") { configureGame() }

// Paquet pour le systeme courant, avec sa propre machine Java et sans aucun fichier du jeu :
// gradle jpackage -> build/jpackage/GeneticSpecies/ ; gradle jpackageZip -> l'archive a distribuer
val launcher = javaToolchains.launcherFor(java.toolchain)
tasks.register<Exec>("jpackage") {
    group = "distribution"
    description = "Cree l'application autonome (jpackage, type app-image)"
    val lib = tasks.named<Sync>("installDist")
    dependsOn(lib)
    val input = layout.buildDirectory.dir("install/gs-jme/lib")
    val output = layout.buildDirectory.dir("jpackage")
    inputs.dir(input)
    outputs.dir(output)
    doFirst {
        delete(output)
        val exe = launcher.get().metadata.installationPath.file("bin/jpackage").asFile.path
        commandLine(exe, "--type", "app-image", "--name", "GeneticSpecies",
            "--app-version", project.version.toString(),
            "--description", "Moteur Java pour Genetic Species",
            "--input", input.get().asFile.path, "--dest", output.get().asFile.path,
            "--main-jar", tasks.named<Jar>("jar").get().archiveFileName.get(),
            "--main-class", "fov.gs.jme.Main",
            // jdk.crypto.ec : telechargement HTTPS ; jdk.unsupported : LWJGL
            "--add-modules", "java.base,java.desktop,java.logging,java.xml,java.management,jdk.crypto.ec,jdk.unsupported")
    }
}
tasks.register<Zip>("jpackageZip") {
    group = "distribution"
    description = "Archive de l'application autonome"
    from(tasks.named("jpackage"))
    from(rootProject.files("THIRD-PARTY.md")) { into("GeneticSpecies") }
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    val os = System.getProperty("os.name").lowercase().substringBefore(' ')
    val arch = System.getProperty("os.arch").replace("amd64", "x64")
    archiveFileName.set("geneticspecies-${project.version}-$os-$arch.zip")
}
