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
    implementation("org.jmonkeyengine:jme3-effects:$jmeVersion")
}

application {
    mainClass.set("fov.gs.jme.Main")
}

tasks.named<JavaExec>("run") {
    enabled = false
}

// gradle play                       -> niveau 01
// gradle play --args="38"           -> niveau 38
// gradle play -Dgs.shot=../shot.png -> capture d'ecran apres quelques images puis sortie
tasks.register<JavaExec>("play") {
    group = "application"
    description = "Lance un niveau : gradle play --args=\"01\""
    mainClass.set("fov.gs.jme.Main")
    classpath = sourceSets["main"].runtimeClasspath
    workingDir = rootProject.projectDir
    doFirst {
        System.getProperties().forEach { k, v ->
            if (k.toString().startsWith("gs.")) systemProperty(k.toString(), v.toString())
        }
    }
}
