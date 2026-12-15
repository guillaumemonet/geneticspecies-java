# Genetic Species — Java / jMonkeyEngine engine

*[Version française](README_fr.md)*

Java engine for **Genetic Species** (Marble Eyes Development, published by Vulcan Software, 1998),
a first-person shooter for the Amiga AGA.

![Level 1, DOOR SEAL guarded by a robot](docs/screenshots/niveau01-door-seal.jpg)

Written entirely in Java 21 on **jMonkeyEngine 3.9**, without emulation: the original files are
decoded on the fly, in memory, when each level loads. The game rules (doors, scripts, lifts, enemy
AI, weapons, body snatching) follow the disassembled 68k code of the original executable.

## Screenshots

| | |
|---|---|
| ![Level 1](docs/screenshots/niveau01-depart.jpg) | ![Level 1, depot](docs/screenshots/niveau01-depot.jpg) |
| Level 1, start | Level 1, the depot |
| ![Level 11](docs/screenshots/niveau11.jpg) | ![Level 12](docs/screenshots/niveau12.jpg) |
| Level 11 | Level 12 and its reflecting floor |
| ![Lift](docs/screenshots/ascenseur.jpg) | ![Menu](docs/screenshots/menu.jpg) |
| Choosing a deck in a lift | The game menu (Esc) |
| ![Death](docs/screenshots/mort.jpg) | ![Installation](docs/screenshots/installation.jpg) |
| Transmission terminated | First start: getting the game files |

## Play without installing anything

The [release](https://github.com/guillaumemonet/geneticspecies-java/releases/latest) provides
`geneticspecies-<version>-windows-x64.zip`. Unzip it and run `GeneticSpecies.exe`, which carries
its own Java.

**The game files are not included.** If none are found on first start, the program offers to:

- **download the 19 official archives from [Aminet](https://aminet.net/package/game/actio/GS-FullGame01)**
  (180 MB), where the authors released the full game, check them and extract them;
- or **use files you already have**: a folder with the `GS-FullGame01.lha` to `GS-FullGame19.lha`
  archives, or the already extracted game.

They go to `.genetic-species-java/jeu` in your user folder (about 310 MB). An interrupted download
resumes where it stopped.

The game then opens as it did on the Amiga: prologue, animation, title, then level 1. Space or
Enter skips a sequence. As in the original, there is no menu at startup: press **Esc** in game.

## Controls

| Key | Action |
|---|---|
| ↑ ↓ or W/Z S | forward, back |
| ← → , mouse | turn |
| A/Q D | strafe |
| right Shift | run |
| left click, Ctrl, right Alt | fire (hold to keep firing) |
| right click, B, Del | transfer probe: take over another body |
| Space, E | doors, switches, yellow terminal of a lift |
| F1 to F3, 1 to 3, wheel | weapon of the body, the two carried objects |
| H, Ins | details of the object in hand (with Shift: of the body) |
| Tab, Caps Lock | portable map |
| backslash | look behind |
| F5 / F9 | save / load |
| F10 | pause |
| Esc | game menu: level code, load, settings, quit |
| Enter | continue after a mission message |

Keys can be redefined in the menu. In a lift: up / down, then Enter.

## Run from source

You need Java 21; the Gradle wrapper takes care of the rest.

```
./gradlew run                                    # opening, then level 1
./gradlew run --args="38"                        # straight to level 38
./gradlew run --args="01 C:/games/GeneticSpecies"  # with your own folder
./gradlew jpackageZip                            # standalone package, in gs-jme/build/distributions/
```

| Option | Effect |
|---|---|
| `-Dgs.langue=French` | language of messages and briefings (English by default; German, Italian…) |
| `-Dgs.intro=false` | without the opening |
| `-Dgs.bloom=off`, `-Dgs.reverb=off`, `-Dgs.particules=off` | without the effects added by the port |
| `-Dgs.god=true`, `-Dgs.giveall=true` | debugging: no damage, all objects |
| `-Dgs.shot=f.png` | captures the window, then exits |

## Structure

| Module | Role |
|---|---|
| `gs-core` | file formats, level scripts, LHA reader and installer: pure Java, no dependency |
| `gs-jme` | jMonkeyEngine game: 3D, enemies, menus, sound, inputs |
| `gs-cli` | checking tools: file inventory, extraction, music |

```
./gradlew test                                                     # tests on made-up files
./gradlew test -Dgs.data=<GeneticSpecies folder> -Dgs.archives=<archives folder>  # and on the real ones
```

The formats, how each one was checked and the detailed state of the port are in
[`docs/FORMATS.md`](docs/FORMATS.md) (in French), with the addresses of the original code.

## Status

The 19 levels of the release load and are linked by their lifts, from level 1 to the ending.
Opening, briefings, menus, scripts, enemies, weapons, saves and ending sequence are in place.
The missions have not yet all been played from start to finish: please
[report](https://github.com/guillaumemonet/geneticspecies-java/issues) anything that blocks.

The CD audio music is not part of the Aminet release, so levels have no music. Saved games use the
engine's own format. An Android version is planned.

## Legal Notice & Game Assets

### Independent engine implementation

This project is an independent reimplementation of the *Genetic Species* engine, developed through
technical analysis, reverse engineering and compatibility testing. It does not include or
redistribute the original game's source code.

### Original game files

**Original game files are not included in this project**, neither in the repository nor in the
releases. The authors made the full game available free of charge on Aminet, under the terms of
`GS-Licence.Txt`: non-commercial use, and redistribution only of the complete, unmodified archives.
It is not in the public domain. The program downloads these archives from Aminet only when the
player asks for it. The screenshots show the engine running.

### Copyright & Trademarks

Genetic Species © 1995-1998 Marble Eyes Development (Per Bloksgaard, Martin Halberg, Tommy Damskov,
Magnus Thielsen), all rights reserved. This project is unofficial and is not affiliated with,
endorsed by, or sponsored by the game's authors or publisher.

### Third-party components

See [THIRD-PARTY.md](THIRD-PARTY.md).

### Credits

Original game: Marble Eyes Development, published by Vulcan Software (1998).
Java engine: **Guillaume Monet**.
