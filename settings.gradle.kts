rootProject.name = "geneticspecies-java"

// Bibliotheque commune des portages (ports/amiga-port-kit), compilee avec le jeu.
includeBuild("../../amiga-port-kit")

include("gs-core")
include("gs-cli")
include("gs-jme")
