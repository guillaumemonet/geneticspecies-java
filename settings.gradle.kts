pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "geneticspecies-java"

// Bibliotheque commune des portages (ports/amiga-port-kit), compilee avec le jeu.
includeBuild("../../amiga-port-kit")

include("gs-core")
include("gs-cli")
include("gs-game")
include("gs-desktop")

// Le module Android ne se configure que si un SDK Android est connu (local.properties ou
// ANDROID_HOME) : sans lui, le jeu PC se construit comme avant.
val androidSdk = run {
    val local = file("local.properties")
    val props = java.util.Properties()
    if (local.isFile) local.inputStream().use { props.load(it) }
    props.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
}
if (androidSdk != null) {
    include("android")
}
