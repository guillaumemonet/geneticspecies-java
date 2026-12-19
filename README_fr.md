# Genetic Species — moteur Java / jMonkeyEngine

*[English version](README.md)*

Moteur Java pour **Genetic Species** (Marble Eyes Development, édité par Vulcan Software, 1998),
un jeu de tir à la première personne pour Amiga AGA.

![Niveau 1, la porte DOOR SEAL gardée par un robot](docs/screenshots/niveau01-door-seal.jpg)

Écrit entièrement en Java 21 sur **jMonkeyEngine 3.9**, sans émulation : les fichiers d'origine sont
décodés à la volée, en mémoire, au chargement de chaque niveau. Les règles du jeu (portes, scripts,
ascenseurs, IA des ennemis, armes, prise de corps) suivent le code 68k désassemblé de l'exécutable
d'origine.

## Captures

| | |
|---|---|
| ![Niveau 1](docs/screenshots/niveau01-depart.jpg) | ![Niveau 1, le dépôt](docs/screenshots/niveau01-depot.jpg) |
| Niveau 1, départ | Niveau 1, le dépôt |
| ![Niveau 11](docs/screenshots/niveau11.jpg) | ![Niveau 12](docs/screenshots/niveau12.jpg) |
| Niveau 11 | Niveau 12 et son sol réfléchissant |
| ![Ascenseur](docs/screenshots/ascenseur.jpg) | ![Menu](docs/screenshots/menu.jpg) |
| Choix d'un étage dans un ascenseur | Le menu du jeu (Échap) |
| ![Mort](docs/screenshots/mort.jpg) | ![Installation](docs/screenshots/installation.jpg) |
| Transmission terminated | Premier lancement : obtenir les fichiers du jeu |

## Jouer sans rien installer

La [release](https://github.com/guillaumemonet/geneticspecies-java/releases/latest) fournit
`geneticspecies-<version>-windows-x64.zip`. Décompressez-le et lancez `GeneticSpecies.exe`, qui
embarque son propre Java.

**Les fichiers du jeu ne sont pas inclus.** Au démarrage, le logo du studio s'affiche pendant la
recherche des fichiers. S'il n'en trouve pas, le programme propose :

- **Télécharger** : les 19 archives officielles sur [Aminet](https://aminet.net/package/game/actio/GS-FullGame01)
  (180 Mo), où les auteurs ont publié le jeu complet gratuitement ; elles sont vérifiées (CRC) et
  décompressées ;
- **Importer des fichiers** : les archives `GS-FullGame01.lha` à `GS-FullGame19.lha` que vous avez
  déjà, ou le dossier où le jeu est déjà installé (utilisé tel quel, sans copie). On peut aussi
  glisser les archives ou le dossier sur la fenêtre.

Les fichiers sont rangés dans `.amiga-ports/geneticspecies/adf`, dans votre dossier utilisateur
(environ 310 Mo). Un téléchargement interrompu reprend à la première archive pas encore
décompressée. Une installation faite par une version précédente (`.genetic-species-java/jeu`) est
reprise telle quelle.

Le jeu s'ouvre ensuite comme sur Amiga : prologue, animation, titre, puis niveau 1. Espace ou Entrée
passe une séquence. Comme dans l'original, il n'y a pas de menu au démarrage : appuyez sur **Échap**
en cours de partie.

## Commandes

| Touche | Action |
|---|---|
| ↑ ↓ ou Z/W S | avancer, reculer |
| ← → , souris | tourner |
| Q/A D | pas de côté |
| Maj droite | courir |
| clic gauche, Ctrl, Alt droite | tirer (maintenir pour tirer en continu) |
| clic droit, B, Suppr | sonde de transfert : prendre un autre corps |
| Espace, E | portes, interrupteurs, terminal jaune d'un ascenseur |
| F1 à F3, 1 à 3, molette | arme du corps, les deux objets portés |
| H, Inser | fiche de l'objet en main (avec Maj : du corps) |
| Tab, Verr. Maj | plan portable |
| antislash | regarder derrière soi |
| F5 / F9 | sauvegarder / reprendre |
| F10 | pause |
| Échap | menu du jeu : code de niveau, reprise, réglages, quitter |
| Entrée | continuer après un message de mission |

Les touches se redéfinissent dans le menu. Dans un ascenseur : haut / bas, puis Entrée.

## Lancer depuis les sources

Il faut Java 21 ; le wrapper Gradle s'occupe du reste.

```
./gradlew run                                    # ouverture, puis niveau 1
./gradlew run --args="38"                        # directement au niveau 38
./gradlew run --args="01 C:/jeux/GeneticSpecies"   # avec votre propre dossier
./gradlew jpackageZip                            # paquet autonome, dans gs-jme/build/distributions/
```

| Option | Effet |
|---|---|
| `-Dgs.langue=French` | langue des messages et des briefings (anglais par défaut ; German, Italian…) |
| `-Dgs.intro=false` | sans l'ouverture |
| `-Dgs.bloom=off`, `-Dgs.reverb=off`, `-Dgs.particules=off` | sans les effets ajoutés par le portage |
| `-Dgs.god=true`, `-Dgs.giveall=true` | débogage : aucun dégât, tous les objets |
| `-Dgs.shot=f.png` | capture la fenêtre, puis quitte |
| `-Dport.adf.dir=<dossier>` | autre dossier où chercher les fichiers ou les archives du jeu |

## Structure

| Module | Rôle |
|---|---|
| `gs-core` | formats de fichiers et scripts des niveaux : Java pur, sans dépendance |
| `gs-jme` | le jeu sous jMonkeyEngine : 3D, ennemis, menus, son, entrées |
| `gs-cli` | outils de vérification : inventaire des fichiers, extraction, musique |

```
./gradlew test                                     # tests sur des fichiers fabriqués
./gradlew test -Dgs.data=<dossier GeneticSpecies>  # et sur les vrais
```

Les formats, la façon dont chacun a été vérifié et l'état détaillé du portage sont dans
[`docs/FORMATS.md`](docs/FORMATS.md), avec les adresses du code d'origine.

## État

Les 19 niveaux de la publication se chargent et sont reliés par leurs ascenseurs, du niveau 1 à la
fin. Ouverture, briefings, menus, scripts, ennemis, armes, sauvegardes et séquence de fin sont en
place. Les missions n'ont pas encore toutes été jouées d'un bout à l'autre :
[signalez](https://github.com/guillaumemonet/geneticspecies-java/issues) tout ce qui bloque.

La musique du CD audio ne fait pas partie de la publication Aminet : les niveaux sont donc sans
musique. Les sauvegardes sont au format du moteur. Une version Android est prévue.

## Mentions légales et données du jeu

### Implémentation indépendante du moteur

Ce projet est une réimplémentation indépendante du moteur de *Genetic Species*, conçue pour reproduire le comportement du jeu d'origine sur les plateformes modernes.

Le moteur a été développé par analyse technique, rétro-ingénierie et tests de compatibilité. Il n'inclut ni ne redistribue le code source propriétaire ni les exécutables du jeu d'origine.

### Fichiers du jeu d'origine

Ce projet nécessite les fichiers du jeu d'origine, l'installation sur disque dur publiée sur Aminet, pour fonctionner.

**Les fichiers du jeu d'origine ne sont pas inclus dans ce projet**, ni dans le dépôt ni dans les releases.

Les auteurs ont mis le jeu complet à disposition gratuitement sur Aminet, selon les termes de `GS-Licence.Txt` : usage non commercial, et redistribution uniquement des archives complètes et non modifiées. Ce n'est pas du domaine public. Le programme ne télécharge ces archives depuis Aminet qu'à la demande du joueur. Les captures d'écran de ce README servent seulement à illustrer le projet.

Eloane Studio n'héberge, ne distribue ni ne fournit de copies non autorisées de données de jeu protégées par le droit d'auteur.

### Droits d'auteur et marques

Genetic Species © 1995-1998 Marble Eyes Development (Per Bloksgaard, Martin Halberg, Tommy Damskov, Magnus Thielsen), tous droits réservés. Les noms, marques, graphismes, musiques et autres éléments propriétaires du jeu restent la propriété de leurs titulaires respectifs.

Ce projet est une implémentation indépendante et non officielle ; il n'est ni affilié, ni approuvé, ni soutenu par les développeurs ou les éditeurs du jeu d'origine.

Ce projet est strictement non commercial. Si un ayant droit souhaite son retrait, il suffit d'ouvrir une *issue* ou de contacter l'auteur.

### Préservation

Ce projet a pour but de préserver le comportement technique et l'expérience de jeu des jeux vidéo classiques, tout en les rendant accessibles sur les systèmes modernes.

Le moteur est fourni à des fins de compatibilité, de préservation et d'éducation.

### Composants tiers

Voir [THIRD-PARTY.md](THIRD-PARTY.md).

### Crédits

Jeu d'origine : **Marble Eyes Development**, édité par Vulcan Software (1998). Version Java : **Guillaume Monet**, [Eloane Studio](https://studio.eloane.fr/). Écran de démarrage, recherche, import et téléchargement des fichiers du jeu : [amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit).

### Soutenir le studio

Ce portage est gratuit et ne sera jamais monétisé. Pour soutenir le studio, de façon entièrement facultative : [studio.eloane.fr](https://studio.eloane.fr/).
