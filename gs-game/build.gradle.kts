plugins {
    `java-library`
}

description = "Le jeu (commun au PC et a Android) : niveaux Genetic Species decodes a la volee depuis les fichiers d'origine, trace par OpenGL (kit)"

dependencies {
    api(project(":gs-core"))
    // bibliotheque commune des portages (ports/amiga-port-kit) : mode 3D (GlGame, Gl), images, son
    api("fr.eloane.kit:kit-display:0.14.1")
    api("fr.eloane.kit:kit-audio:0.14.1")
}
