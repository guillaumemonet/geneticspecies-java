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

*Captures du moteur actuel. Tout est lu directement dans les fichiers du jeu : murs, sol et
plafond du niveau, objets animés, halos translucides rendus d'après les tables de mélange
d'origine, ennemis orientés selon l'angle de vue, portes qui s'ouvrent avec leur son,
lampes qui clignotent, départ du joueur, collisions avec les murs et les portes fermées.
Ces captures datent des premières versions : combat, interface, menus et IA ont été ajoutés depuis.*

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
./gradlew run                                            # ouverture (prologue, animation, titre) puis niveau 01
./gradlew run --args="38 C:/jeux/Genetics/GeneticSpecies"
```

Touches du manuel d'origine : flèches haut/bas pour avancer et reculer, gauche/droite pour tourner,
Maj droite pour courir, Alt droite pour tirer, Espace pour ouvrir une porte, actionner un interrupteur
ou choisir un étage sur le terminal jaune d'un ascenseur (haut/bas, Entrée pour partir), F1 à F3 pour l'arme du corps
et les deux objets portés (au-dessus d'un objet, inventaire plein : F2/F3 l'échangent), Help (ici H
ou Inser, tenue ; avec Maj : la créature incarnée) pour la fiche de l'objet en main, Suppr pour la
sonde de transfert, antislash pour regarder derrière soi, F10 pour la pause, Verr. Maj pour le plan.
En plus : ZQSD/WASD, souris pour regarder, clic gauche ou Ctrl pour tirer, clic droit ou B pour la
sonde, 1 à 3 comme F1 à F3, E comme Espace. Entrée : continuer après un message de mission.
F5 : sauvegarder, F9 : reprendre (la mort ramène au dernier point de contrôle ou BioShifter).
Débogage (pas dans le jeu) : F11 mode dieu (aucun dégât), F12 « give all » (santé pleine, tous les
objets du niveau, munitions au maximum, inventaire sans limite) ; les mêmes en codes « god » et
« giveall » dans « level code », ou au lancement `-Dgs.god=true`, `-Dgs.giveall=true`. Molette :
objet suivant / précédent.
Langue des messages et briefings : `-Dgs.langue=French` (anglais par défaut).
Vue toujours horizontale, comme le jeu. Vol libre sans collisions : `-Dgs.fly=true` puis F (débogage). Page suivante / précédente : changer de niveau.
Échap : menu du jeu (exit to os, level code, load saved game, quit game, return to game) ; Échap + ~ : sortie rapide. Le manuel attribue à Échap une éjection hors du corps hôte, absente du jeu publié (la touche y ouvre ce menu, $4F79C).
Niveaux présents : 01, 02, 03, 05, 06, 07, 11, 12, 19, 21, 22, 24, 25, 29, 31, 33, 34, 38, 39.

## Modules

| Module    | Rôle |
|-----------|------|
| `gs-core` | Décodage des formats, en Java pur et sans dépendance. Point d'entrée : `Level.load(dossier, "01")` |
| `gs-jme`  | Rendu jMonkeyEngine : conversion en mémoire vers des `Texture2D`, maillage des murs, sprites |
| `gs-cli`  | Outils de vérification : `probe` (inventaire des fichiers), `extract` (PNG/WAV pour contrôle visuel, à garder hors du dépôt) et `music` (musique de fin en WAV) |

```
./gradlew test -Dgs.data=../sources/Genetics/GeneticSpecies   # tests, dont ceux sur les vrais fichiers
./gradlew :gs-cli:cli --args="probe ../sources/Genetics/GeneticSpecies"
./gradlew run -Dgs.shot=capture.png                         # capture automatique puis sortie
```

Les tests unitaires fabriquent leurs propres faux fichiers. Les tests sur les fichiers
d'origine ne tournent qu'avec `-Dgs.data`.

## Formats décodés

Chaque format est documenté dans la Javadoc de sa classe, avec les adresses du code de
l'exécutable d'origine (`GeneticSpecies.Exe`, 68020) qui confirment la lecture.

| Fichier | Contenu | État |
|---|---|---|
| en-tête commun | `Genetic_Species.` + nom, table de pointeurs relogés, deux sommes de contrôle | complet, sommes vérifiées sur tous les fichiers |
| `LevelNN.Map` | grille 256 × 128 des murs, zones, graphe de déplacement des ennemis (nœuds en entrées 8+n, nœuds par zone en 0x108+z, matrice des prochains sauts en entrée 7), objets placés, ennemis, départ du joueur, palette, réglages du niveau, fichiers empruntés à d'autres niveaux | en grande partie ; graphe vérifié sur les 19 niveaux |
| `LevelNN.Walls` | 64 textures 128 × 128 en bandes de 32 colonnes ; murs animés ; textures d'interrupteurs | complet |
| `LevelNN.Floors` | sol (entrées 0-15) et plafond (16-31) : variantes par zone, animation | complet |
| `LevelNN.Objects` | sprites en colonnes RLE dans une boîte de 128 lignes ; fiches d'objets (animation au repos, destruction, résistance) ; ennemis par blocs de 64 (8 directions × 8 poses) avec leur fiche (résistance, mort, dégâts) ; portes et panneaux `0xD00`+ avec leurs images d'ouverture ; sons de chaque objet par événement (ouverture, fermeture, destruction…) | images, fiches d'objets, portes ; fiches d'ennemis partielles |
| `LevelNN.Samples` | 256 sons PCM 8 bits, avec fréquence, volume, priorité et boucle ; joués dans jME en 3D | complet |
| `LevelNN.Alpha` | 13 tables 256 × 256 : mélange des images translucides, et table d'ombrage (256 niveaux) | complet ; translucidité ajustée sur les tables, ombrage exact |
| `TrueGenetic.24Bit` | tables du mode carte graphique 24 bits ($5FF60) : 18 tables 256 × 256 × `[B, G, R, 0]`, associées à chaque table `Alpha` par sa signature T[0x7F7F] ; fonctions par canal pour les sprites et les textes, index → couleur ombrée pour le décor | complet : translucidité et ombrage exacts (le mélange des sprites y est linéaire par canal, rendu à une unité près en alpha prémultiplié) |
| `StageNN.langue` | réseau des ascenseurs (la destination `0xFE` termine la partie) ; **scripts des niveaux** (entrée 0x582 pour l'étape, 0x582 + unité du niveau) : blocs de conditions et d'actions exécutés à chaque image — portes verrouillées, cartes d'accès, corps requis, interrupteurs, minuteries, variables, ordres aux ennemis ; messages traduits (entrée 0x593 + n) | ascenseurs ; interpréteur de scripts (portes, cartes, corps, murs, messages, minuteries, variables, ordres aux ennemis, ambiances sonores, éclairage, minuterie) ; sauvegarde au format du moteur (le format d'origine `S:Genetic.SavedGame` n'est pas repris) |
| `LevelNN.Explode` | projectiles et explosions : le jeu recopie sa table à la place des entrées 0x100-0x8FF d'`Objects` ; l'arme n tire l'image 0x100 + 64 n, dont la fiche donne vol, impact, rayon et dégâts de zone | projectiles et impacts dans le moteur |
| `Viewer1-3.Pictures` | briefings montrés en arrivant dans une étape : groupes de 17 entrées (16 langues, dans l'ordre du jeu, puis la palette), pages 320 × 256 en 8 plans non entrelacés | affichés dans le moteur, dans la langue choisie |
| `LevelFE.Objects` | séquence de fin, jouée par `LevelFE.Map` (petit programme « GS-outtro » que le jeu lance en quittant vers `0xFE`) : 6 pages 640 × 256 (8 plans non entrelacés, palette RGB, durées des fondus à 50 Hz), générique défilant 640 × 2048 en 32 couleurs, musique au format Tracker Packer 3 (`CPLX_TP3`, un ProTracker compacté) | pages, générique et musique joués dans le moteur (lecteur TP3 en Java pur) |
| `Winsiz*` | une version par largeur de vue : tables de projection, **armes vues en main** (entrée 0 : 4 images par objet d'inventaire, repos et tir, sous forme de *sprites compilés* — du code 68000 qui recopie les pixels — exécutés par un petit interpréteur Java), fiches des 32 armes (entrée 11 : dégâts, cadence, munitions, chargeur, vitesse et durée du projectile) ; police et icônes de l'interface (entrées 6 et 7, lignes de droite à gauche) | armes en main, fiches d'armes, police, fond des menus (entrée 5) ; tables de projection du rendu logiciel (entrées 1 à 3, 8 à 10) inutiles au rendu 3D ; entrée 4 (image du viseur laser) remplacée par un point |
| `Gs-Foreword.Dat`, `Gs-Intro.Dat` | prologue (4 pages) et titre (10 pages) : même format que `LevelFE.Objects`, sans générique, chacun avec sa musique TP3 | joués à l'ouverture |
| `GS-Anim*.SPL` | animation d'introduction : un fichier CDXL standard (« PAN », lu par `Playanim` = cdgsxl) découpé en 10 morceaux ; 4 214 images 275 × 140 en HAM8, son 8 bits à 11 025 Hz (`xlspeed=280` du script de lancement) | jouée à l'ouverture, les morceaux enchaînés en mémoire |

L'arme vue en main n'est pas une image mais du code : chaque image est un sous-programme
68000 (`move`/`movem` depuis les pixels vers la vue, une ligne par tour de `dbra`) que le
jeu appelle par `jsr`. Le moteur n'émule pas le processeur : il lit ces huit instructions
comme une liste de copies de pixels. Le joueur commence dans le corps donné par l'en-tête
du niveau (+0x48) et tient l'arme de la fiche de ce corps (+0x4E).

### Vérifications

Chaque convention a été tranchée par les données ou par le code d'origine, et la plupart
sont couvertes par les tests sur les 19 niveaux :

- **ordre rangée / colonne** des objets : 0 objet dans un mur, contre 80 à 95 % en l'inversant ;
- **cap du joueur** (0 = +X, 384 = +Z sur 1536) : au moins 7 cases libres devant lui au départ
  de chaque niveau, 2 à 3 avec les autres conventions ;
- **sens des textures murales** : une case montre toujours sa propre bande (les concepteurs
  répètent des bandes isolées comme des carreaux : le panneau de la cabine d'ascenseur du
  niveau 02 n'existe que dans la bande 3 de la texture 62) ; les colonnes suivent les
  coordonnées du monde, « DOOR SEAL » se lit sur les faces nord et est ;
- **sens des sprites** : les personnages tiennent leur arme de la main droite ;
- **murs** : toute cellule pleine qui touche une case ouverte est un mur (le bit `0x0200`
  n'est pas un indicateur de visibilité, contrairement à une première hypothèse) ;
- **halos** : la table de mélange n° 8 éclaircit le décor vers le blanc, comme dans le jeu ;
- **hauteur des sprites** : toute image s'inscrit dans une boîte de 128 lignes comptées depuis
  le haut (aucun pixel sous la ligne 128 dans les 7708 images) ;
- **objets à ramasser** : l'octet +0x22 de la fiche vaut 02 (inventaire), 04 (énergie) ou
  08 (soin) pour exactement les 586 objets ramassables placés dans les 19 niveaux ;
- **portes** : axe et largeur lus dans les paramètres de l'objet placé ; la largeur égale
  celle du passage dans 1057 cas, et les inscriptions se lisent dans les deux axes ;
- **animations** : l'octet de comportement des fiches distingue boucle (gemmes), intervalles
  aléatoires (lampes) et animation déclenchée (portes), sans exception sur les 19 niveaux ;
- **sons** : six tableaux par événement dans `Objects` (d0 = 1 à 6 de la routine $5230C), lus
  chez tous les appelants : 1 ambiance, 2 ramassage / choix d'une arme, 3 objet touché / fin
  de vol d'un projectile, 4 porte qui s'ouvre / arme vide, 5 porte qui se ferme / départ d'un
  projectile / cri d'attaque d'un ennemi, 6 destruction / rechargement ; un son absent de la
  banque n'est pas joué, comme dans le jeu ;
- **explosions** : l'image est la séquence de destruction de l'objet lui-même (une image tous
  les +0x2C ticks) ; une citerne est entourée d'objets invisibles (sa coque) dont la
  destruction est la boule de feu. Souffle ($555F0, 17 ticks après) : carré de +0x28 cases,
  dégâts +0x29 × 16 × côté / distance de Manhattan (énergie : +0x2A), case centrale épargnée ;
  l'octet +0x25 dit qui est touché par les tirs (bit 4) et par les souffles (bit 2) ;
- **collisions** : la case de départ est libre dans les 19 niveaux ; les portes fermées ne
  figurent pas dans la grille (passage central libre sous 854 portes), le moteur les ajoute ;
  comme le jeu ($5E958), un objet solide bloque sa case et ses quatre voisines ;
- **zones de sol** : les cases ouvertes marquées `0x80 + e` sont des lignes de déclencheurs
  qui changent le sol et le plafond ($54208) ; dans les zones ainsi délimitées, sol et
  plafond prennent la couleur des murs (cyan, orange…) ;
- **ascenseurs** : les listes de destinations du fichier `Stage` de la dizaine du niveau
  ($5BB84) forment un réseau cohérent : chaque liaison vise un niveau présent et un point
  d'arrivée existant ;
- **assombrissement** : la courbe distance → niveau est recalculée à l'identique de la boucle
  68000 ($5E626) ; la table d'ombrage multiplie chaque couleur par (1 − L/255).

![Plan du niveau 38 reconstitué depuis LevelNN.Map](docs/screenshots/niveau38-plan.jpg)

*Plan du niveau 38 : murs à la couleur de leur texture, objets en jaune, objets spéciaux en magenta.*

## Feuille de route

- [x] Conteneur, palette, murs, sols, sprites, sons, plan, ennemis, départ du joueur
- [x] Rendu jMonkeyEngine : sol et plafond du niveau, objets animés, translucidité, ennemis orientés
- [x] Assombrissement à la distance calculé comme le jeu (courbe de l'en-tête, table d'ombrage)
- [x] Portes et panneaux en position fermée
- [x] Ouverture des portes avec leur son, objets animés
- [x] Murs animés (ventilateurs…), ennemis infranchissables
- [x] Interrupteurs muraux (bascule de texture et son)
- [x] Changement de niveau dans le moteur (Page suivante / précédente)
- [x] Ascenseurs : menu des destinations, arrivée dans la bonne cabine du niveau visé
- [x] Fin de la partie (destination `0xFE` des ascenseurs) : pages de fin en fondu et générique défilant, comme `LevelFE.Map` ; musique « gs-game over » jouée par un lecteur TP3 en Java (`./gradlew :gs-cli:cli --args="music <dossier> fin.wav"` pour l'écouter seule)
- [x] Animations des ennemis (8 directions ; marche, tir, coup reçu, étourdissement, mort) et IA d'origine ($57A32 : états, ordres, graphe de chemins, combat, fuite, bruit)
- [x] Collisions : marge de la grille, objets solides (fiche +0x25), portes fermées
- [x] Fermeture automatique des portes avec leur son
- [x] Premier combat : tir, ennemis touchés et tués (poses du jeu), objets destructibles
- [x] Ennemis : poste, alerte au bruit, vue, poursuite, tir (dégâts lus dans leur fiche) ; santé du joueur
- [x] Recherche de chemin pour la poursuite (champ de distances sur la grille)
- [x] Objets à ramasser : soins, énergie, inventaire de 3 places (classe +0x22 de la fiche)
- [x] Arme en main : celle du corps incarné, images de repos et de tir ; touches 1 à 4 pour l'arme du corps ou un objet ramassé
- [x] Scripts des niveaux : portes verrouillées, cartes d'accès (« objet en main » devant la porte), corps incarné, interrupteurs, briefings et messages (Entrée pour continuer), minuteries et variables
- [x] Scripts : ordres aux ennemis (inactif, passif, garde qui tient sa position et tire à vue, attaque immédiate)
- [x] Scripts : sources sonores d'ambiance (action 21 : objets dynamiques 0xD80+ dont la table de sons 0xDA0 donne le son en boucle)
- [x] Errance des ennemis par le graphe de la carte (nœuds, zones, matrice des prochains sauts), comme l'état 0 du jeu
- [x] Caractéristiques des armes (fiches de Winsiz) : dégâts, cadence, munitions, portée ; résistance du joueur = force du corps × multiplicateur du niveau ; ennemis armés de leur propre arme
- [x] Projectiles : images de `Explode` (arme n → image 0x100 + 64 n), vitesse et durée de la fiche d'arme, images d'impact, explosions à zone d'effet (rayon +0x28) ; tirs ennemis esquivables
- [x] État des niveaux revisités : portes, objets détruits ou ramassés, murs changés, scripts (dont ceux de l'étape)
- [x] Sauvegarde : points de contrôle des scripts (action 23), F5 / F9 ; fichier dans le dossier de l'utilisateur (`~/.genetic-species-java/partie.properties`)
- [x] Sons des projectiles (tables 0x800-0x805 de `Explode`)
- [x] Interface à la police d'origine (Winsiz, entrées 6 et 7), comme sur les captures du manuel : munitions en bas à gauche, santé en barre le long du bord gauche, icônes des objets portés sur le bord droit
- [x] Écran d'ascenseur comme le jeu ($5BBF0) : la vue est assombrie sur les rectangles des niveaux de l'étape et sur les cages qui les relient (entrées 0x00-0x17F des fichiers `StageNN`), l'étage choisi pulse ; haut / bas, Entrée. La fin (`0xFE`) n'est proposée qu'au niveau 38 : choix de ma part, l'original la propose aussi dans les cabines de départ des niveaux 01 et 11
- [x] Scripts : sons (action 18), éclairage du niveau (actions 25 et 26, courbe d'assombrissement), animations d'objets (actions 10 et 11) ; capsule bioshifter = sauvegarde (messages 98 et 99). Les pistes du CD audio (action 20) ne font pas partie de la publication
- [x] Objets explosifs (citernes…) : souffle du jeu (carré +0x28, dégâts +0x29/+0x2A selon la distance de Manhattan, 17 ticks de délai), coques invisibles qui prennent feu, réactions en chaîne
- [x] Panneaux 0x0Dxx sans axe (deux premiers octets des paramètres nuls) : blocs pleins à quatre faces (caissons d1f du niveau 01, consoles d04 du niveau 02)
- [x] Menus du jeu lus dans `GeneticSpecies.Exe` (table $53E08, textes depuis $11788, tracé $5A4A8 : positions au quart de ligne, écriture caractère par caractère) : terminaux muraux (attribut de texture bit 9 : menu du jeu, bit 10 : mot de passe), Échap (menu 37), informations, crédits, réglages (préférences enregistrées dans `~/.genetic-species-java/preferences.properties`), langues, touches redéfinissables, ascenseur (« decklift selector », « decklift failure »)
- [x] Codes de niveau et de triche tapés dans « level code » (liste lue dans l'exécutable, $600A2) ; niveaux absents de la publication signalés
- [x] Plan portable (Verr. Maj ou Tab ; pavé + / − taille, Ctrl + pavé + / − luminosité) : fenêtre en haut à gauche, une case par pixel, cases connues par la table +0x30 ($52730) ; « view area blueprint » : plan de la station. Le jeu reporte au chargement les cases marquées 0x0200 ; leur ajout en cours de partie n'est pas retrouvé (ici : murs vus)
- [x] Curseur des menus : pavé sur le premier caractère de l'élément choisi (table +0x34, ligne 0x50, $5AB26 ; plancher de contraste, l'effet de la table n'étant pas linéaire)
- [x] Équivalents jME de ce que le jeu faisait en logiciel : collisions du joueur par le moteur physique (Bullet, `-Dgs.physique=off`), halo lumineux des lampes et explosions (BloomFilter, `-Dgs.bloom=off`), réverbération des couloirs (OpenAL EFX, `-Dgs.reverb=off`), étincelles des explosions (particules, `-Dgs.particules=off`)
- [x] Sol réfléchissant du niveau 12 (en-tête +0x56 : autre routine de murs $5D638, reflet des colonnes mélangé au sol par la table 15)
- [x] Fond des menus ($5AD00) : motif de `Winsiz` (entrée 5, 320 × 250) passé par la table `Alpha` de l'en-tête +0x32, en fondu ; écran d'ascenseur avec sa table +0x34 (ligne 0x60)
- [x] Messages à la police du jeu (Winsiz), lignes centrées, couleur par la table `LevelNN.Alpha` choisie par le script ($50928)
- [x] Scripts : condition 18 (toujours fausse, $517D8) ; actions 7 (table d'ombrage du rendu : éclairage rouge d'alerte, table 13 du niveau 02), 8 (effet au contact d'un objet, +0x14 : barrières qui blessent, coupées par les scripts), 16 (minuterie à l'écran), 19 (objet en main retiré), 27 (élan annulé)
- [x] Armes : son de départ du projectile, clic à vide, rechargement tous les +0x08 coups (son et délai +0x26), son au choix de l'arme
- [x] Ouverture du jeu comme le script de lancement : prologue, animation CDXL (HAM8 + son), titre ; jouée quand on lance sans numéro de niveau (`-Dgs.intro=false` pour la passer)
- [x] Briefings d'étape (`Viewer`) et langue des textes : `-Dgs.langue=French` (ou German, Italian…, noms des fichiers `StageNN`)
- [x] Sonde de transfert (B ou clic droit) : vol piloté, dégâts de résistance et d'énergie (en-tête +0x42/+0x44) ; une créature dont l'énergie (+0x5A) passe sous zéro est étourdie, et la sonde suivante prend son corps (arme, résistance, objets permis) en laissant l'ancien sur place

## Crédits

Genetic Species © 1995-1998 Marble Eyes Development (Per Bloksgaard, Martin Halberg,
Tommy Damskov, Magnus Thielsen), tous droits réservés. Ce projet n'est ni affilié à ses
auteurs ni approuvé par eux ; il ne fait que lire les fichiers qu'ils ont mis à disposition.
