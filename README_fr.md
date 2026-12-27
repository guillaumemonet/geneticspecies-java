# Genetic Species, en Java

*[English version](README.md)*

Le jeu Amiga **Genetic Species** (Marble Eyes Development, Vulcan Software, 1998) en Java, pour **PC et Android**, lancé
**à partir des fichiers du jeu d'origine**. Le dépôt ne contient aucune donnée du jeu. C'est un portage de fan, non
officiel et à but non lucratif.

C'est un jeu de tir à la première personne pour Amiga AGA. Le moteur est écrit entièrement en Java, sans émulation, et
tracé en OpenGL (LWJGL sur PC, OpenGL ES sur Android) par
[amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit). Les fichiers d'origine sont décodés en mémoire au
chargement de chaque niveau. Les règles du jeu (portes, scripts, ascenseurs, IA des ennemis, armes, prise de corps)
viennent du programme d'origine désassemblé et de nombreux tests de son comportement (voir
[Origine des sources](#origine-des-sources)).

## Captures d'écran

![Niveau 1, la porte DOOR SEAL gardée par un robot](docs/screenshots/niveau01-door-seal.jpg)

| | |
|:---:|:---:|
| ![Niveau 1](docs/screenshots/niveau01-depart.jpg) | ![Niveau 1, le dépôt](docs/screenshots/niveau01-depot.jpg) |
| Niveau 1, départ | Niveau 1, le dépôt |
| ![Niveau 11](docs/screenshots/niveau11.jpg) | ![Niveau 12](docs/screenshots/niveau12.jpg) |
| Niveau 11 | Niveau 12 et son sol réfléchissant |
| ![Ascenseur](docs/screenshots/ascenseur.jpg) | ![Menu](docs/screenshots/menu.jpg) |
| Choix d'un étage dans un ascenseur | Le menu du jeu (Échap) |
| ![Mort](docs/screenshots/mort.jpg) | ![Installation](docs/screenshots/installation.jpg) |
| Transmission terminated | Premier lancement : obtenir les fichiers du jeu |

![Version Android, pad tactile](docs/screenshots/android.jpg)

*Version Android, pad tactile*

*Ces images sont tirées de ce portage en fonctionnement. Le nom, le titre, les graphismes et tous les éléments d'origine
de Genetic Species restent la propriété de leurs auteurs et ayants droit respectifs (Marble Eyes Development).*

## Jouer

Téléchargez la dernière version depuis la page [Releases](../../releases/latest) :

- **PC (Windows)** : `geneticspecies-<version>-windows-x64.zip`, à décompresser, puis lancer **`GeneticSpecies.exe`**.
  Java est inclus, il n'y a rien à installer.
- **Android** (8.0 ou plus récent) : `geneticspecies-<version>.apk`, à ouvrir sur le téléphone en autorisant
  l'installation depuis cette source.

Le jeu s'ouvre ensuite comme sur Amiga : prologue, animation, titre, puis niveau 1. Espace ou Entrée passe une séquence.
Comme dans l'original, il n'y a pas de menu au démarrage : appuyez sur **Échap** en cours de partie.

## Les données du jeu

Le portage a besoin des fichiers du jeu complet, que ses développeurs, Marble Eyes Development, ont choisi de publier
gratuitement sur [Aminet](https://aminet.net/package/game/actio/GS-FullGame01) en juin 2001. Ils ne sont ni dans ce
dépôt, ni dans les releases.

| Archives | Source | Édition |
|---|---|---|
| `GS-FullGame01.lha` à `GS-FullGame19.lha` (environ 180 Mo) | Aminet, `game/actio` | version commerciale complète, la plus récente, installée sur disque dur |

Au premier lancement, le logo d'Eloane Studio s'affiche pendant leur recherche. S'ils manquent, le programme propose :

- **Télécharger** : les 19 archives, directement sur Aminet, seulement à la demande du joueur. Elles sont vérifiées (CRC)
  et décompressées ; un téléchargement interrompu reprend à la première archive pas encore décompressée ;
- **Importer des fichiers** : les archives que vous avez déjà, ou le dossier où le jeu est déjà installé (utilisé tel
  quel, sans copie). On peut aussi les glisser sur la fenêtre.

Les fichiers sont rangés dans `~/.amiga-ports/geneticspecies/adf` sur PC (environ 310 Mo) et dans le stockage de
l'application sur Android. Une installation faite par une version précédente (`~/.genetic-species-java/jeu`) est reprise
telle quelle.

## Commandes

| Action | Clavier et souris | Manette | Tactile |
|---|---|---|---|
| Avancer, reculer | ↑ ↓ ou Z/W S | Croix / stick | Pad |
| Tourner | ← →, souris | Croix / stick | Pad, ou glisser sur l'image |
| Pas de côté | Q/A D | — | — |
| Courir | Maj droite | — | — |
| Tirer (maintenir pour tirer en continu) | clic gauche, Ctrl, Alt droite | A | FIRE |
| Portes, interrupteurs, terminal jaune d'un ascenseur | Espace, E | B | OPEN |
| Continuer après un message, valider | Entrée | X | ENTER |
| Sonde de transfert : prendre un autre corps | clic droit, B, Suppr | Y | PROBE |
| Arme du corps, les deux objets portés | F1 à F3, 1 à 3, molette | L, R | ITEM |
| Fiche de l'objet en main (avec Maj : du corps) | H, Inser | — | — |
| Plan portable | Tab, Verr. Maj | Select | MAP |
| Regarder derrière soi | antislash | — | — |
| Sauvegarder / reprendre | F5 / F9 | — | — |
| Pause | Pause, P | — | — |
| Menu du jeu : code de niveau, reprise, réglages, quitter | Échap | Start | MENU |
| Résolution de la 3D / plein écran / rendu | F10 / F11 / F12 | — | — |

Les touches se redéfinissent dans le menu, où l'on trouve aussi « toujours courir ». Dans un ascenseur : haut / bas, puis
Entrée. Le premier clic dans la fenêtre capture la souris. Le mode dieu et « give all » s'obtiennent par leurs codes de
niveau.

Les sauvegardes et les réglages sont dans `~/.genetic-species-java` sur PC et dans le stockage de l'application sur
Android.

## Construire

```
./gradlew run                                      # ouverture, puis niveau 1
./gradlew run --args="38"                          # directement au niveau 38
./gradlew run --args="01 C:/jeux/GeneticSpecies"   # avec votre propre dossier
./gradlew test                                     # tests sur des fichiers fabriqués
./gradlew test -Dgs.data=<dossier GeneticSpecies>  # et sur les vrais
./gradlew jpackageZip                              # version Windows, dans gs-desktop/build/distributions
./gradlew :android:assembleRelease                 # version Android (SDK Android dans local.properties)
```

Java 21 (JDK) ; le wrapper Gradle est fourni. L'écran de démarrage, la recherche des fichiers, la fenêtre, les rendus, les
manettes, le pad tactile et la sortie du son viennent d'[amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit),
qui est compilé avec le jeu et doit se trouver deux dossiers plus haut :

```bash
git clone https://github.com/guillaumemonet/amiga-port-kit.git ports/amiga-port-kit
git clone https://github.com/guillaumemonet/geneticspecies-java.git ports/geneticspecies-java/geneticspecies-java
cd ports/geneticspecies-java/geneticspecies-java
./gradlew run          # Windows : gradlew.bat run
```

| Option | Effet |
|---|---|
| `-Dgs.langue=French` | langue des messages et des briefings (anglais par défaut ; German, Italian…) |
| `-Dgs.intro=false` | sans l'ouverture |
| `-Dgs.particules=off` | sans les étincelles ajoutées par le portage |
| `-Dport.adf.dir=<dossier>` | autre dossier où chercher les fichiers ou les archives du jeu |

## Notes techniques

| Module | Rôle |
|---|---|
| `gs-core` | formats de fichiers et scripts des niveaux : Java pur, sans dépendance |
| `gs-game` | le jeu, commun au PC et à Android : 3D, ennemis, menus, son, entrées ; petit moteur de scène OpenGL |
| `gs-desktop` | lanceur PC : fenêtre, clavier et souris, son |
| `android` | application Android : lanceur du kit, écran de jeu, pad tactile |

**La carte graphique fait le tracé.** Les shaders calculent la position de chaque sommet, l'assombrissement à la distance
(d'après les tables du jeu), la transparence, les sprites « verre », le sol réfléchissant et les étincelles. Les niveaux
restent dans la mémoire graphique, libérée quand on les quitte.

**Le processeur garde les règles** : ennemis, scripts, collisions et projectiles avancent de 50 pas par seconde, de la même
façon sur toutes les machines. Il calcule aussi l'image qui fond de l'écran de mort et les images de l'animation
d'ouverture, où chaque pixel dépend du précédent.

## Différences connues

- La musique du CD audio ne fait pas partie de la publication Aminet : les niveaux sont sans musique.
- Les sauvegardes sont au format du moteur.
- Les explosions lancent des étincelles absentes de l'original (`-Dgs.particules=off` les retire).
- Le plan portable se complète avec les murs que voit le joueur ; la règle exacte de l'original n'a pas été retrouvée.
- Les 19 niveaux se chargent et sont reliés par leurs ascenseurs, du niveau 1 à la fin, mais les missions n'ont pas encore
  toutes été jouées d'un bout à l'autre : [signalez](../../issues) tout ce qui bloque.

## Origine des sources

Aucun code source d'origine n'a été publié. Le portage a été écrit à partir du programme d'origine : son exécutable a été
désassemblé et étudié, et son comportement vérifié par de nombreux tests. Le moteur est un code Java nouveau ; aucun octet
du programme d'origine n'est inclus dans ce dépôt.

Pendant le jeu, le portage lit l'exécutable dans les fichiers du joueur, pour les données qu'il contient : textes des
menus, tables et images.

## Mentions légales et données du jeu

### Implémentation indépendante du moteur

Ce projet est une réimplémentation indépendante du moteur de *Genetic Species*, conçue pour reproduire le comportement du
jeu d'origine sur les plateformes modernes.

Le moteur a été écrit à partir du programme d'origine, par désassemblage et tests de comportement (voir
[Origine des sources](#origine-des-sources)). Il n'inclut ni ne redistribue le code source propriétaire ni les exécutables
du jeu d'origine.

### Ayants droit

Une recherche des titulaires des droits a été menée en décembre 2026 (ce n'est pas un avis juridique) :

- *Genetic Species* a été développé par **Marble Eyes Development**, une équipe danoise de quatre personnes : Per
  Bloksgaard, Martin Halberg, Tommy Damskov et Magnus Thielsen, avec Simon Ravn et Zafar Iqbal. Il a été édité en 1998 par
  **Vulcan Software Limited**. Les termes du contrat d'édition ne sont pas publics.
- La licence fournie avec le jeu nomme un seul titulaire : « Genetic Species © 1995-1998. Marble Eyes Development. All
  Rights Reserved. »
- **C'est l'équipe elle-même qui a choisi de publier le jeu complet** : Per Bloksgaard l'a déposé sur Aminet en juin 2001,
  « as a final tribute to the Amiga community » (en dernier hommage à la communauté Amiga).
- Cette licence (`GS-Licence.Txt`) autorise l'usage non commercial et la redistribution gratuite, mais uniquement des
  archives complètes et non modifiées. Le jeu n'est pas dans le domaine public, et la licence ne dit rien des portages
  comme celui-ci.
- Vulcan Software Limited existe toujours. Aucune trace d'un droit restant n'a été trouvée.

Une demande d'autorisation pour ce portage non commercial, sans aucune donnée du jeu, doit être adressée à Marble Eyes
Development ; ce README sera mis à jour avec sa réponse. D'ici là, toute demande de retrait sera suivie sans discussion.

### Fichiers du jeu d'origine

Ce projet nécessite des fichiers du jeu d'origine pour fonctionner.

**Les fichiers du jeu d'origine ne sont pas inclus dans ce projet**, ni dans le dépôt, ni dans le paquet PC, ni dans l'APK.

Le programme ne télécharge les archives que sur Aminet, où les auteurs les ont publiées, seulement à la demande du joueur,
et ne les modifie pas. En les utilisant, le joueur accepte les termes de `GS-Licence.Txt`.

Eloane Studio n'héberge, ne distribue ni ne fournit de copies non autorisées de données de jeu protégées par le droit
d'auteur.

### Captures d'écran

Les captures d'écran de ce README sont tirées de ce portage en fonctionnement, seulement pour illustrer le projet. Le nom,
le titre, les graphismes et tous les éléments d'origine du jeu qui y figurent restent la propriété de leurs auteurs et
ayants droit respectifs.

### Droits d'auteur et marques

Genetic Species © 1995-1998 Marble Eyes Development, tous droits réservés. Les noms, marques, graphismes, musiques et
autres éléments propriétaires de *Genetic Species* restent la propriété de leurs titulaires respectifs.

Ce projet est une implémentation indépendante et non officielle ; il n'est ni affilié, ni approuvé, ni soutenu par les
développeurs ou les éditeurs du jeu d'origine.

Ce projet est strictement non commercial. Si un ayant droit souhaite son retrait, il suffit d'ouvrir une *issue* ou de
contacter l'auteur.

### Licence

Le code de ce dépôt est sous [licence MIT](LICENSE). Elle ne couvre ni les données du jeu, que ce dépôt ne contient pas, ni
le nom et le logo d'Eloane Studio : voir
[branding/LICENSE.md](https://github.com/guillaumemonet/amiga-port-kit/blob/main/branding/LICENSE.md) dans amiga-port-kit.
Les bibliothèques livrées avec la version PC sont listées dans [THIRD-PARTY.md](THIRD-PARTY.md).

### Préservation

Ce projet a pour but de préserver le comportement technique et l'expérience de jeu des jeux vidéo classiques, tout en les
rendant accessibles sur les systèmes modernes.

Le moteur est fourni à des fins de compatibilité, de préservation et d'éducation.

## Crédits

Jeu d'origine : **Marble Eyes Development** (Per Bloksgaard, Martin Halberg, Tommy Damskov, Magnus Thielsen, avec Simon
Ravn et Zafar Iqbal), édité par **Vulcan Software** (1998). Version Java :
**[Guillaume Monet](https://github.com/guillaumemonet)**, [Eloane Studio](https://studio.eloane.fr/). Écran de démarrage,
recherche, import et téléchargement des fichiers, affichage et son :
[amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit).
