# Plan de fin du portage

État au 23 novembre 2026. Ce plan part de l'audit du code, des données, du désassemblage
(`GeneticSpecies.Exe`) et du manuel d'origine. Chaque lot se termine par des tests, des
captures de vérification et un commit ; on ne passe au suivant qu'une fois le précédent
vérifié en jeu.

Effort : **P** petit (moins d'une demi-journée), **M** moyen, **G** gros.

## Déjà fait

Tous les formats de données sont décodés et lus à la volée :
- décor : murs, sols, sprites, portes, caissons ;
- son : sons, musique TP3 ;
- couleurs : tables `Alpha` et `TrueGenetic.24Bit` ;
- séquences : intro CDXL, briefings, fin et crédits ;
- interface : armes en main, police, fond des menus ;
- scripts : tous les codes présents dans les données sont reconnus.

Les règles de jeu suivantes sont en place :
- tir, projectiles, explosions et souffle d'origine ;
- sonde et prise de corps ;
- ascenseurs ;
- objets : gemmes, croix, inventaire F1-F3, échange ;
- Help, pause, sauvegarde, reprise après la mort.

## Lot 1 — Menus et terminaux (G) — fait (commits 817e8c3 a 602672d)

Reste du lot : effet des reglages « brightness », « window size » et « floor and ceiling »
(retenus mais sans effet) ; mots de passe des terminaux bit 10 (aucun dans les niveaux publies).

Les ordinateurs du décor ouvrent les menus du jeu. C'est la plus grosse partie visible qui manque.

1. **Format des menus** (M). Descripteurs `$53E08`, `$53E1C`, `$53E84`, `$53E88`… ; routine de
   tracé `$5A4A8` ; textes de l'exécutable avec leurs codes de mise en page (bits 6 et 7) ;
   tables d'actions `$53027`, `$5304F`, `$530CF`, `$530E3`, `$530E7`.
2. **Moteur de menus** (M) : fond (déjà fait), sélection, validation, retour. Sons communs
   de l'en-tête `+0x6C`, `+0x6D`, `+0x71`, `+0x72`.
3. **Terminaux** (P) : murs dont la texture porte les bits 8, 9 ou 10 de son attribut
   (`Walls`, entrée 256 ; dispatch `$52B90`). Espace ouvre le menu correspondant.
4. **Menu principal** (M) : exit, information (crédits, area blueprint, marble eyes), level
   code, load saved game, config settings, engine settings, return to game.
5. **Options** (M) :
   - taille de vue, détails, luminosité ;
   - audio, langue ;
   - toujours courir, difficulté ;
   - viseur laser, affichage des munitions et de l'arme ;
   - touches.

   Elles sont enregistrées dans un fichier de préférences local, l'équivalent de
   `ENVARC:Genetic.Prefs`.
6. **Ascenseur en panne** (P) : texte « decklift failure » de l'exécutable.
7. **Codes de niveau et de triche** (P) : saisie `$5A3E2`, comparaison `$60CF0`, codes
   `$613A6`-`$615F5`.
8. **Plan portable** (M) : Verr. Maj, pavé +/- pour la taille, Ctrl +/- pour la luminosité.
   Il faut d'abord retrouver sa routine et ses données.

## Lot 2 — Joueur (M) — fait (b7d5acf, 120ed4a, 99f051e, 79b83a2)

Ejection (manuel : Echap) : absente du jeu publie. Les ecrans de touches listent toutes
les commandes, sans ejection ; Echap y ouvre le menu ($4F79C). Le manuel ne correspond pas
a cette version.

Fait : hauteur des yeux (+0x58), viseur laser, difficulte (easy : resistance doublee),
degats des scripts par tick, souffle sur le joueur confirme (le code fullcircle retire
justement les bits +0x25 qui le rendent touchable). Non resolu : tables d'acceleration
($541E0-$54204 : tables de transition remplies au demarrage, contenu non retrouve) ;
ejection (routine introuvable par le corps courant $5637E ni par les degats).

1. **Vitesse réelle** (M). Remplacer l'étalonnage « soldat = 6 cases/s » par le calcul du
   jeu : `$53578`-`$53700`, tables d'accélération `$541E8`-`$54204`, correction de cadence
   `$56436`, élan du joueur (+0x76, annulé par l'action 27).
2. **Éjection hors du corps (Échap)** (M). Trouver la routine ; les touches étant
   redéfinissables, chercher par la table des touches et par `$50CE8`. Ensuite, la sortie
   rapide passe à Échap + `~`, comme dans le manuel.
3. **Hauteur des yeux selon le corps** (P). Champ probable : +0x58 de la fiche (le face hugger
   est près du sol).
4. **Viseur laser** (P) : fiche d'arme +0x2C, `Winsiz` entrée 4, routine `$4FE6C`.
5. **Bits de la fiche d'arme** (P) : +0x0C bit 3 (arme montée, ramassage impossible) et
   bit 5 ; +0x1A.
6. **Difficulté** (P) : facteur de dégâts Easy/Normal.
7. **Souffle sur le joueur** (P) : vérifier que le joueur est bien dans la grille des objets
   touchés (`$555F0`). Aujourd'hui, une citerne tue à 3 cases.

## Lot 3 — IA ennemie d'origine (G) — fait (7885fd1, 7bcae40)

EnemyBrain : etats 0-9, ordres $60E50, graphe, decision courage, combat, fuite, garde,
bruit, portes ; ticks de 1/50 s interpoles a l'affichage ; vitesses = fiche / 2 unites par
tick (aussi pour le joueur, ce qui regle le point 2.1).

1. **Champs de la fiche ennemi** (M) :
   - vue +0x38, vitesses +0x3A/+0x3C, agressivité +0x4A ;
   - +0x50, hauteur +0x58, +0x64/+0x66.

   Les codes de triche donnent des indices : `rushhour` met +0x3A/3C à 0x40, `astronomical`
   met +0x38 à 0x100, `elite` met +0x4A à 6.
2. **Machine d'états** (G) : boucle `$57A42` et suivantes, table d'ordres `$60E50`. Elle
   comprend :
   - patrouille (ordres 6 et 7), arrivée (8) ;
   - pistage de la dernière position vue (le « patch » du manuel, avec retour en arrière) ;
   - fuite, appel à l'aide, ragots ;
   - alarmes qui font quitter leur poste aux gardes ;
   - cris d'attaque (sons d0 = 4 et 5, minuterie +0x5E de 40 ticks).
3. **Poursuite par le graphe de chemins** (M), comme l'errance, à la place du champ de
   distances.
4. **Supprimer les constantes choisies** (P) : `HEARING`, `SIGHT`, `ENEMY_SPEED`,
   `ATTACK_RANGE`, `ATTACK_DELAY`, `WANDER_SPEED`, `STUN_SECONDS`.
5. **Ennemi étourdi teinté de bleu** (P).

## Lot 4 — Monde et rendu (M) — fait en grande partie (ff2d7ad a adf356a)

Fait : cadences +0x2C (objets, eclats, portes), objets poses conserves, sprites paralleles a
l'ecran, sons communs des menus et de la pause, sol reflechissant du niveau 12 (+0x56).
Verifie sans effet visible : defilement sol / plafond (+0x4C-0x5E : vitesses nulles dans les
19 niveaux ; seul +0x5A decale une texture aux niveaux 11 et 39), +0x4A identique partout.
Reste : +0x60 (6 au niveau 05), +0x62, +0x68, entree 6 de Map, 0x578 de StageNN.

1. **Cadences d'animation** (P) : partout l'octet +0x2C ($55132). Concerne les poses des
   ennemis, les portes (`DOOR_FPS`, `DOOR_OPEN_SECONDS`), les objets au repos et les murs
   animés.
2. **En-tête des niveaux** (M) :
   - +0x4A/+0x4B (rendu) ;
   - +0x4C-0x52 et +0x58-0x5E (près de l'animation du sol) ;
   - +0x56 (mode spécial du niveau 12) ;
   - +0x62 et +0x68 ;
   - entrée 6 de `Map` et entrée 0x578 de `StageNN`.
3. **Tables de couleur de l'en-tête restantes** (P) : +0x2E, +0x30, +0x38, +0x3A ; repérer
   leurs usages.
4. **Objets posés au sol** (P) : les garder dans l'état du niveau et dans la sauvegarde.
5. **Grandes images coupées par les murs proches** (P) : explosions.
6. **Sons communs restants** (P) : +0x70, +0x73, +0x77, +0x78, +0x79.

## Lot 5 — Sauvegarde, fin, finitions (P à M) — fin verifiee depuis le niveau 38 (ffd2718)

1. **Sauvegarde** : capsule BioShifter, points de contrôle, zone d'état `StageNN` 0x580-0x581.
   Le format d'origine `S:Genetic.SavedGame` (`$51E84`/`$5B3B0`) est facultatif.
2. **Capture d'écran** façon jeu (facultatif).
3. **Fin de partie** : vérifier l'enchaînement depuis le niveau 38 et les crédits.

## Lot 7 — Equivalents jME (demande du 23/11) — fait (514785e, b07d52e, 9e1241c)

Collisions par Bullet (joueur en capsule de rayon 0,1, decor, portes, objets, ennemis),
halo (bloom), reverberation (EFX), etincelles (particules). Chacun se coupe par -Dgs.*=off.

## Lot 6 — Qualité, en continu

1. **README et commentaires** : corriger les passages périmés relevés par l'audit
   (« pas encore de combat », « tir instantané », graphe « pas décodé »…).
2. **Tests** :
   - les 19 niveaux se chargent ;
   - aucun script ne signale d'action non reproduite après N secondes ;
   - format des menus et des préférences.
3. **Parcours de vérification** par niveau, avec captures : départ, ascenseur, terminal,
   combat, explosion.

## Ordre proposé

1. Lot 1 (menus et terminaux).
2. Lot 2.1 (vitesse réelle), qui conditionne aussi les ennemis.
3. Lot 3 (IA).
4. Lots 2 (reste) et 4.
5. Lot 5.

Le lot 6 accompagne chaque lot.
