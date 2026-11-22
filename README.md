# geneticspecies-java

Moteur Java compatible avec les données de **Genetic Species**, le jeu de tir en 3D
sorti sur Amiga AGA en 1998 (Marble Eyes Development, édité par Vulcan Software).

Écrit entièrement en Java 21 sur **jMonkeyEngine 3.9**, sans émulation : les fichiers
d'origine sont décodés à la volée, en mémoire, au chargement de chaque niveau.

![Niveau 01, la porte « DOOR SEAL » gardée par un robot](docs/screenshots/niveau01-door-seal.jpg)

| | |
|---|---|
| ![Niveau 01, départ](docs/screenshots/niveau01-depart.jpg) | ![Niveau 07](docs/screenshots/niveau07.jpg) |
| ![Niveau 11](docs/screenshots/niveau11.jpg) | ![Niveau 21](docs/screenshots/niveau21.jpg) |

*Captures du moteur actuel : murs, sols, plafonds, objets et ennemis sont lus directement
dans les fichiers du jeu. Pas encore d'éclairage, ni de portes ou d'animation.*

---

## Aucune donnée du jeu dans ce dépôt

Les auteurs ont rendu le jeu complet gratuit sur Aminet
([`game/actio/GS-FullGame01..19.lha`](https://aminet.net/package/game/actio/GS-FullGame01)),
sous la licence `GS-Licence.Txt` : usage non commercial, redistribution uniquement
des archives complètes et non modifiées. Ce n'est **pas** du domaine public.

Ce dépôt ne contient donc que du code et quelques captures d'écran. Le joueur télécharge
lui-même les 19 archives, les décompresse, et le moteur lit les fichiers d'origine sans
les modifier ni les convertir sur disque.

## Démarrage

1. Télécharger les 19 archives `GS-FullGame01.lha` à `GS-FullGame19.lha` depuis Aminet.
2. Les extraire dans un même dossier (7-Zip lit le format LHA). On obtient
   `Genetics/GeneticSpecies/` avec les fichiers `LevelNN.*`.
3. Placer ce dossier à côté du dépôt (`../sources/Genetics/GeneticSpecies`), ou donner
   son chemin en second argument.

```
./gradlew :gs-jme:play --args="01"                       # niveau 01
./gradlew :gs-jme:play --args="38 C:/jeux/Genetics/GeneticSpecies"
```

Déplacements : ZQSD/WASD et souris. Échap pour quitter.
Niveaux présents : 01, 02, 03, 05, 06, 07, 11, 12, 19, 21, 22, 24, 25, 29, 31, 33, 34, 38, 39.

### Carte graphique

Au démarrage, le moteur affiche la carte graphique utilisée. Sur un portable à double
carte, Windows donne la puce **intégrée** à `java.exe`, car le programme ne peut pas
choisir sa carte lui-même. Le moteur le signale alors en rouge à l'écran. Correctif :
Paramètres Windows → Système → Affichage → Graphiques → ajouter `java.exe` et
`javaw.exe` → « Hautes performances ».

## Modules

| Module    | Rôle |
|-----------|------|
| `gs-core` | Décodage des formats, en Java pur et sans dépendance. Point d'entrée : `Level.load(dossier, "01")` |
| `gs-jme`  | Rendu jMonkeyEngine : conversion en mémoire vers des `Texture2D`, maillage des murs, sprites |
| `gs-cli`  | Outils de vérification : `probe` (inventaire des fichiers) et `extract` (PNG/WAV pour contrôle visuel, à garder hors du dépôt) |

```
./gradlew test -Dgs.data=../sources/Genetics/GeneticSpecies   # tests, dont ceux sur les vrais fichiers
./gradlew :gs-cli:cli --args="probe ../sources/Genetics/GeneticSpecies"
./gradlew :gs-jme:play -Dgs.shot=capture.png                  # capture automatique puis sortie
```

Les tests unitaires fabriquent leurs propres faux fichiers. Les tests sur les fichiers
d'origine ne tournent qu'avec `-Dgs.data`.

## Formats décodés

Chaque format est documenté dans la Javadoc de sa classe, avec les adresses du code de
l'exécutable d'origine (`GeneticSpecies.Exe`, 68020) qui confirment la lecture.

| Fichier | Contenu | État |
|---|---|---|
| en-tête commun | `Genetic_Species.` + nom, table de pointeurs relogés, deux sommes de contrôle | complet, sommes vérifiées sur tous les fichiers |
| `LevelNN.Map` | grille 256 × 128 des murs, zones, objets placés, ennemis, départ du joueur, palette, fichiers empruntés à d'autres niveaux | en grande partie |
| `LevelNN.Walls` | 64 textures 128 × 128 en bandes de 32 colonnes | complet |
| `LevelNN.Floors` | 8 textures de sol et plafond 256 × 256 | images oui, attribution par case non |
| `LevelNN.Objects` | images de sprites en colonnes RLE (objets, effets, ennemis par blocs de 64) | images oui, fiches non |
| `LevelNN.Samples` | 256 sons PCM 8 bits, avec fréquence, volume, priorité et boucle | complet |
| `LevelNN.Alpha` | 13 tables de transparence 256 × 256 | repéré, non branché |
| `LevelNN.Explode`, `Winsiz*`, `Stage*`, `Gs-Intro.Dat`, `GS-Anim*.SPL` | | à faire |

![Plan du niveau 38 reconstitué depuis LevelNN.Map](docs/screenshots/niveau38-plan.jpg)

*Plan du niveau 38 : murs à la couleur de leur texture, objets en jaune, objets spéciaux en magenta.*

## Feuille de route

- [x] Conteneur, palette, murs, sols, sprites, sons, plan, ennemis, départ du joueur
- [x] Premier rendu jMonkeyEngine
- [ ] Sol et plafond par case, éclairage ou assombrissement à la distance
- [ ] Portes et objets spéciaux (`0x0Dxx`), textures animées
- [ ] Sons dans jME (`AudioData` créé en mémoire)
- [ ] Animations des ennemis (8 directions), comportement
- [ ] Collisions, armes, interface

## Crédits

Genetic Species © 1995-1998 Marble Eyes Development (Per Bloksgaard, Martin Halberg,
Tommy Damskov, Magnus Thielsen), tous droits réservés. Ce projet n'est ni affilié à ses
auteurs ni approuvé par eux ; il ne fait que lire les fichiers qu'ils ont mis à disposition.
