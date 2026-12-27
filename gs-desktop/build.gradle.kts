plugins {
    application
}

description = "Genetic Species sur PC : fenetre OpenGL (LWJGL), son OpenAL, lanceur du kit"

dependencies {
    implementation(project(":gs-game"))
    // logo du studio, recherche, import et telechargement des fichiers du jeu
    implementation("fr.eloane.kit:kit-launcher-desktop:0.14.1")
    // fenetre calee sur 50 Hz, rendus, plein ecran, manettes, souris ; son
    implementation("fr.eloane.kit:kit-display-desktop:0.14.1")
    implementation("fr.eloane.kit:kit-audio-desktop:0.14.1")
}

val mainClassName = "fr.eloane.gs.desktop.GeneticSpecies"

application {
    mainClass.set(mainClassName)
}

// config_adf.json (racine du depot) : fichiers attendus et archives Aminet, lu par le lanceur du kit
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("config_adf.json"))
}

// gradle run                        -> ouverture du jeu puis niveau 01 (depuis la racine du projet)
// gradle run --args="38"            -> niveau 38
// gradle run -Dgs.shot=../shot.png  -> capture d'ecran apres quelques images puis sortie
// -Dkit.screenshot=<png> -Dkit.screenshot.after=N : capture de la fenetre par le kit
fun JavaExec.configureGame() {
    group = "application"
    description = "Lance le jeu : gradle run --args=\"01\""
    mainClass.set(mainClassName)
    classpath = sourceSets["main"].runtimeClasspath
    // les donnees se trouvent a cote du projet
    workingDir = rootProject.projectDir
    doFirst {
        System.getProperties().forEach { k, v ->
            val key = k.toString()
            if (key.startsWith("gs.") || key.startsWith("kit.") || key == "port.adf.dir") {
                systemProperty(key, v.toString())
            }
        }
    }
}

tasks.named<JavaExec>("run") { configureGame() }
tasks.register<JavaExec>("play") { configureGame() }

// --------------------------------------------------------------------------------------
// Paquet autonome pour le systeme courant (jpackage, app-image) : sa propre machine Java,
// aucun fichier du jeu. gradle :gs-desktop:jpackageZip -> build/distributions/
// --------------------------------------------------------------------------------------

/** Le systeme courant, sous la forme que LWJGL donne a ses jars de natifs. */
val nativesClassifier: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val name = when {
        os.contains("win") -> "windows"
        os.contains("mac") -> "macos"
        else -> "linux"
    }
    when {
        arch == "amd64" || arch == "x86_64" -> name
        arch == "aarch64" -> "$name-arm64"
        else -> "$name-$arch"
    }
}

/** Nom du systeme dans le nom de l'archive publiee. */
val platform: String = nativesClassifier + if (nativesClassifier.contains("-")) "" else "-x64"

val runtimeDir = layout.buildDirectory.dir("jpackage-input")
val packageDir = layout.buildDirectory.dir("jpackage")

/** Le jar du jeu et ses dependances, sans les natifs LWJGL des autres systemes. */
val collectRuntime by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Rassemble le jar du jeu et ses dependances pour jpackage"
    from(tasks.named("jar"))
    from(configurations.runtimeClasspath) {
        exclude { file ->
            val name = file.name
            name.contains("-natives-") && !name.endsWith("-natives-$nativesClassifier.jar")
        }
    }
    into(runtimeDir)
}

val launcher = javaToolchains.launcherFor(java.toolchain)
val jpackage by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Cree l'application autonome (jpackage, type app-image)"
    dependsOn(collectRuntime)
    val input = runtimeDir.get().asFile
    val out = packageDir.get().asFile
    val mainJar = tasks.named<Jar>("jar").get().archiveFileName.get()
    inputs.dir(input)
    outputs.dir(out)
    doFirst {
        out.deleteRecursively()
        out.mkdirs()
    }
    val exe = launcher.get().metadata.installationPath.file("bin/jpackage").asFile.path
    commandLine(exe, "--type", "app-image", "--name", "GeneticSpecies",
        "--app-version", project.version.toString(),
        "--vendor", "Eloane Studio",
        "--description", "Genetic Species (Marble Eyes, 1998), porte en Java",
        "--input", input.path, "--dest", out.path,
        "--main-jar", mainJar,
        "--main-class", mainClassName,
        "--java-options", "-Xss4m",
        // java.desktop : lanceur (Swing) ; jdk.crypto.ec : telechargement HTTPS ; jdk.unsupported : LWJGL
        "--add-modules", listOf("java.base", "java.desktop", "java.logging", "java.management", "java.prefs",
            "java.xml", "jdk.crypto.ec", "jdk.unsupported").joinToString(","))
}

val jpackageZip by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Archive de l'application autonome, prete a publier"
    dependsOn(jpackage)
    from(packageDir)
    from(rootProject.files("THIRD-PARTY.md", "LICENSE")) { into("GeneticSpecies") }
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    archiveFileName.set("geneticspecies-${project.version}-$platform.zip")
}
