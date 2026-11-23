plugins {
    application
}

description = "Moteur jMonkeyEngine : niveaux Genetic Species decodes a la volee depuis les fichiers d'origine"

val jmeVersion = "3.9.0-stable"

dependencies {
    implementation(project(":gs-core"))
    implementation("org.jmonkeyengine:jme3-core:$jmeVersion")
    implementation("org.jmonkeyengine:jme3-desktop:$jmeVersion")
    implementation("org.jmonkeyengine:jme3-lwjgl3:$jmeVersion")
    implementation("org.jmonkeyengine:jme3-effects:$jmeVersion") // FilterPostProcessor
    implementation("org.jmonkeyengine:jme3-jbullet:$jmeVersion") // physique (Bullet en Java pur)
}

application {
    mainClass.set("fov.gs.jme.Main")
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
            if (k.toString().startsWith("gs.")) systemProperty(k.toString(), v.toString())
        }
    }
}

tasks.named<JavaExec>("run") { configureGame() }
tasks.register<JavaExec>("play") { configureGame() }
