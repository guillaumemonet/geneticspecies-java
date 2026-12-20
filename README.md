# Genetic Species — Java engine (Windows, Android)

*[Version française](README_fr.md)*

Java engine for **Genetic Species** (Marble Eyes Development, published by Vulcan Software, 1998),
a first-person shooter for the Amiga AGA.

![Level 1, DOOR SEAL guarded by a robot](docs/screenshots/niveau01-door-seal.jpg)

Written entirely in Java 21, without emulation, drawn with OpenGL (LWJGL on PC, OpenGL ES on Android)
through [amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit): the original files are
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
its own Java. For Android (8.0 or later), install `geneticspecies-<version>.apk`.

**The game files are not included.** At start-up the studio logo is shown while the program looks
for them. If none are found, it offers:

- **Download**: the 19 official archives from [Aminet](https://aminet.net/package/game/actio/GS-FullGame01)
  (180 MB), where the authors released the full game for free; they are checked (CRC) and
  extracted;
- **Import files**: the `GS-FullGame01.lha` to `GS-FullGame19.lha` archives you already have, or the
  folder where the game is already installed (used as is, not copied). Archives or the folder can
  also be dropped on the window.

Files go to `.amiga-ports/geneticspecies/adf` in your user folder (about 310 MB). An interrupted
download resumes at the first archive not yet extracted. An installation made by a previous version
(`.genetic-species-java/jeu`) is picked up as is.

On Android, the same choices appear at first launch; files stay in the app's storage.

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
| Pause, P | pause |
| Esc | game menu: level code, load, settings, quit |
| Enter | continue after a mission message |

Keys can be redefined in the menu. In a lift: up / down, then Enter. The first click in the window
captures the mouse.

The window keys come from amiga-port-kit: **F10** 3D resolution (Amiga, low, high, screen),
**F11** full screen, **F12** rendering (sharp pixels, scanlines, CRT…). God mode and "give all" are
reached with their level codes. Gamepads work as well.

On Android, a touch pad is drawn beside the picture: the cross moves and turns, FIRE fires, OPEN
opens doors, ENTER confirms, PROBE launches the probe, MAP and MENU at the top; dragging on the picture
turns the view. Gamepads and physical keyboards work too.

## Run from source

You need Java 21; the Gradle wrapper takes care of the rest.

```
./gradlew run                                    # opening, then level 1
./gradlew run --args="38"                        # straight to level 38
./gradlew run --args="01 C:/games/GeneticSpecies"  # with your own folder
./gradlew jpackageZip                            # standalone package, in gs-desktop/build/distributions/
./gradlew :android:assembleRelease               # Android APK (needs the Android SDK in local.properties)
```

| Option | Effect |
|---|---|
| `-Dgs.langue=French` | language of messages and briefings (English by default; German, Italian…) |
| `-Dgs.intro=false` | without the opening |
| `-Dgs.particules=off` | without the sparks added by the port |
| `-Dgs.god=true`, `-Dgs.giveall=true` | debugging: no damage, all objects |
| `-Dgs.shot=f.png` | captures the picture, then exits |
| `-Dgs.keys=40:RETURN+,50:RETURN-` | testing: keys pressed (`+`) and released (`-`) at given game steps |
| `-Dport.adf.dir=<folder>` | another folder where the game files or archives are looked for |

## Structure

| Module | Role |
|---|---|
| `gs-core` | file formats and level scripts: pure Java, no dependency |
| `gs-game` | the game, shared by PC and Android: 3D, enemies, menus, sound, inputs; small OpenGL scene engine |
| `gs-desktop` | PC launcher: window, keyboard and mouse, sound (amiga-port-kit) |
| `android` | Android app: kit launcher, game screen, touch pad |
| `gs-cli` | checking tools: file inventory, extraction, music |

```
./gradlew test                                    # tests on made-up files
./gradlew test -Dgs.data=<GeneticSpecies folder>  # and on the real ones
```

The formats, how each one was checked and the detailed state of the port are in
[`docs/FORMATS.md`](docs/FORMATS.md) (in French), with the addresses of the original code.

## Status

The 19 levels of the release load and are linked by their lifts, from level 1 to the ending.
Opening, briefings, menus, scripts, enemies, weapons, saves and ending sequence are in place.
The missions have not yet all been played from start to finish: please
[report](https://github.com/guillaumemonet/geneticspecies-java/issues) anything that blocks.

The CD audio music is not part of the Aminet release, so levels have no music. Saved games use the
engine's own format.

## Legal Notice & Game Assets

### Independent Engine Implementation

This project is an independent reimplementation of the *Genetic Species* engine, designed to reproduce the original game's behavior on modern platforms.

The engine has been developed through technical analysis, reverse engineering and compatibility testing. It does not include or redistribute the original game's proprietary source code or executables.

### Original Game Files

This project requires the original game files, the hard-disk installation released on Aminet, to run.

**Original game files are not included in this project**, neither in the repository nor in the releases.

The authors made the full game available free of charge on Aminet, under the terms of `GS-Licence.Txt`: non-commercial use, and redistribution only of the complete, unmodified archives. It is not in the public domain. The program downloads these archives from Aminet only when the player asks for it. The screenshots in this README only illustrate the project.

Eloane Studio does not host, distribute, or provide unauthorized copies of copyrighted game assets.

### Copyright & Trademarks

Genetic Species © 1995-1998 Marble Eyes Development (Per Bloksgaard, Martin Halberg, Tommy Damskov, Magnus Thielsen), all rights reserved. All names, trademarks, graphics, music, and other proprietary assets of the game remain the property of their respective copyright holders.

This project is an independent, unofficial implementation and is not affiliated with, endorsed by, or sponsored by the original game's developers or publishers.

This project is strictly non-commercial; if a rights holder wishes it to be taken down, just open an issue or contact the author.

### Preservation

The purpose of this project is to preserve the technical behavior and gameplay experience of classic video games while making them accessible on modern systems.

The engine is provided for compatibility, preservation, and educational purposes.

### Third-Party Components

See [THIRD-PARTY.md](THIRD-PARTY.md).

### Credits

Original game: **Marble Eyes Development**, published by Vulcan Software (1998). Java version: **Guillaume Monet**, [Eloane Studio](https://studio.eloane.fr/en/). Start-up screen, game file search, import and download: [amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit).
