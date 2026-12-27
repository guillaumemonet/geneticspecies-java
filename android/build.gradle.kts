import java.util.Properties

// L'application Android : le meme jeu que sur PC (gs-core, gs-game), sans le lanceur PC
// (gs-desktop), avec le lanceur et l'ecran de jeu du kit (OpenGL ES, pad tactile, manettes).
//
// Comme sur PC, l'APK ne contient aucune donnee du jeu : au premier lancement, le lanceur du
// kit telecharge les archives publiees sur Aminet par les ayants droit (ou importe un dossier
// ou des archives deja presentes) et en extrait les fichiers dans le stockage de l'appli.

plugins {
    id("com.android.application") version "9.5.3"
}

repositories {
    google()
    mavenCentral()
}

android {
    namespace = "fr.eloane.gs.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.guillaumemonet.geneticspecies"
        minSdk = 26          // java.nio.file, utilise par le kit et le jeu
        targetSdk = 36
        versionName = rootProject.version.toString()
        // 0.3.0 -> 300 : un code par version publiee
        versionCode = rootProject.version.toString().split(".")
                .map { it.toInt() }.let { (a, b, c) -> a * 10_000 + b * 100 + c }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // le jeu commun a toutes les plateformes
    sourceSets {
        getByName("main") {
            java.directories.add("../gs-core/src/main/java")
            java.directories.add("../gs-game/src/main/java")
        }
    }

    // La signature de publication se lit dans keystore.properties (hors depot) ; sans lui,
    // la version « release » est signee avec la cle de debogage.
    val keystore = rootProject.file("keystore.properties")
    if (keystore.isFile) {
        val props = Properties().apply { keystore.inputStream().use { load(it) } }
        signingConfigs {
            create("publication") {
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("publication") ?: signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources.excludes += listOf("META-INF/*.md", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    // bibliotheque commune des portages (ports/amiga-port-kit) : lanceur (logo, recherche,
    // import et telechargement), ecran de jeu, mode 3D GLES, pad tactile ; son par AudioTrack
    implementation("fr.eloane.kit:kit-display-android:0.14.1")
    implementation("fr.eloane.kit:kit-audio-android:0.14.1")
}

/** Copie config_adf.json (racine du depot) dans les assets, ou le lanceur commun le lit. */
abstract class PortConfigAsset : DefaultTask() {
    @get:InputFile
    abstract val config: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.mkdirs()
        config.get().asFile.copyTo(File(out, "config_adf.json"), overwrite = true)
    }
}

val portConfigAsset = tasks.register<PortConfigAsset>("portConfigAsset") {
    config.set(layout.projectDirectory.file("../config_adf.json"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(portConfigAsset, PortConfigAsset::outputDir)
    }
}
