# Genetic Species, in Java

*[Version française](README_fr.md)*

The Amiga game **Genetic Species** (Marble Eyes Development, Vulcan Software, 1998) in Java, for **PC and Android**,
running **from the original game files**. The repository contains no game data. This is an unofficial, non-profit
fan port.

It is a first-person shooter for the Amiga AGA. The engine is written entirely in Java, without emulation, and drawn
with OpenGL (LWJGL on PC, OpenGL ES on Android) through
[amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit). The original files are decoded in memory when each
level loads. The game rules (doors, scripts, lifts, enemy AI, weapons, body snatching) come from the disassembled
original program and from many tests of its behaviour (see [Origin of the sources](#origin-of-the-sources)).

## Screenshots

![Level 1, DOOR SEAL guarded by a robot](docs/screenshots/niveau01-door-seal.jpg)

| | |
|:---:|:---:|
| ![Level 1](docs/screenshots/niveau01-depart.jpg) | ![Level 1, depot](docs/screenshots/niveau01-depot.jpg) |
| Level 1, start | Level 1, the depot |
| ![Level 11](docs/screenshots/niveau11.jpg) | ![Level 12](docs/screenshots/niveau12.jpg) |
| Level 11 | Level 12 and its reflecting floor |
| ![Lift](docs/screenshots/ascenseur.jpg) | ![Menu](docs/screenshots/menu.jpg) |
| Choosing a deck in a lift | The game menu (Esc) |
| ![Death](docs/screenshots/mort.jpg) | ![Installation](docs/screenshots/installation.jpg) |
| Transmission terminated | First start: getting the game files |

![Android version, touch pad](docs/screenshots/android.jpg)

*Android version, touch pad*

*These pictures are taken from this port running. The Genetic Species name, title, graphics and all original assets
remain the property of their respective authors and rights holders (Marble Eyes Development).*

## Playing

Download the latest version from the [Releases](../../releases/latest) page:

- **PC (Windows)**: `geneticspecies-<version>-windows-x64.zip`, unzip it and run **`GeneticSpecies.exe`**. Java is
  included, there is nothing to install.
- **Android** (8.0 or newer): `geneticspecies-<version>.apk`, open it on the phone and allow installation from that
  source.

The game then opens as it did on the Amiga: prologue, animation, title, then level 1. Space or Enter skips a sequence.
As in the original, there is no menu at the start: press **Esc** during the game.

## The game data

The port needs the files of the full game, which its developers, Marble Eyes Development, chose to release for free on
[Aminet](https://aminet.net/package/game/actio/GS-FullGame01) in June 2001. They are neither in this repository nor in
the releases.

| Archives | Source | Edition |
|---|---|---|
| `GS-FullGame01.lha` to `GS-FullGame19.lha` (about 180 MB) | Aminet, `game/actio` | full and latest commercial version, hard-disk installation |

On first launch, the Eloane Studio logo is shown while the program looks for them. If they are missing, it offers:

- **Download**: the 19 archives, straight from Aminet, only when the player asks for it. They are checked (CRC) and
  extracted; an interrupted download resumes at the first archive not yet extracted;
- **Import files**: the archives you already have, or the folder where the game is already installed (used as is, not
  copied). They can also be dropped on the window.

Files go to `~/.amiga-ports/geneticspecies/adf` on PC (about 310 MB) and to the application's own storage on Android.
An installation made by an earlier version (`~/.genetic-species-java/jeu`) is picked up as is.

## Controls

| Action | Keyboard and mouse | Gamepad | Touch |
|---|---|---|---|
| Move forward, back | ↑ ↓ or W/Z S | D-pad / stick | Pad |
| Turn | ← →, mouse | D-pad / stick | Pad, or drag on the picture |
| Strafe | A/Q D | — | — |
| Run | right Shift | — | — |
| Fire (hold to keep firing) | left click, Ctrl, right Alt | A | FIRE |
| Doors, switches, yellow terminal of a lift | Space, E | B | OPEN |
| Continue after a message, confirm | Enter | X | ENTER |
| Transfer probe: take over another body | right click, B, Del | Y | PROBE |
| Weapon of the body, the two carried objects | F1 to F3, 1 to 3, wheel | L, R | ITEM |
| Details of the object in hand (with Shift: of the body) | H, Ins | — | — |
| Portable map | Tab, Caps Lock | Select | MAP |
| Look behind | backslash | — | — |
| Save / load | F5 / F9 | — | — |
| Pause | Pause, P | — | — |
| Game menu: level code, load, settings, quit | Esc | Start | MENU |
| 3D resolution / full screen / rendering | F10 / F11 / F12 | — | — |

Keys can be redefined in the menu; "always run" is there too. In a lift: up / down, then Enter. The first click in the
window captures the mouse. God mode and "give all" are reached with their level codes.

Saved games and settings are kept in `~/.genetic-species-java` on PC and in the application's own storage on Android.

## Building

```
./gradlew run                                      # opening, then level 1
./gradlew run --args="38"                          # straight to level 38
./gradlew run --args="01 C:/games/GeneticSpecies"  # with your own folder
./gradlew test                                     # tests on made-up files
./gradlew test -Dgs.data=<GeneticSpecies folder>   # and on the real ones
./gradlew jpackageZip                              # Windows version, in gs-desktop/build/distributions
./gradlew :android:assembleRelease                 # Android version (Android SDK in local.properties)
```

Java 21 (JDK); the Gradle wrapper is provided. The start-up screen, file search, window, renderings, gamepads, touch pad
and sound output come from [amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit), which is built with the
game and must sit two folders up:

```bash
git clone https://github.com/guillaumemonet/amiga-port-kit.git ports/amiga-port-kit
git clone https://github.com/guillaumemonet/geneticspecies-java.git ports/geneticspecies-java/geneticspecies-java
cd ports/geneticspecies-java/geneticspecies-java
./gradlew run          # Windows: gradlew.bat run
```

| Option | Effect |
|---|---|
| `-Dgs.langue=French` | language of messages and briefings (English by default; German, Italian…) |
| `-Dgs.intro=false` | without the opening |
| `-Dgs.particules=off` | without the sparks added by the port |
| `-Dport.adf.dir=<folder>` | another folder where the game files or archives are looked for |

## Technical notes

| Module | Role |
|---|---|
| `gs-core` | file formats and level scripts: pure Java, no dependency |
| `gs-game` | the game, shared by PC and Android: 3D, enemies, menus, sound, inputs; small OpenGL scene engine |
| `gs-desktop` | PC launcher: window, keyboard and mouse, sound |
| `android` | Android application: kit launcher, game screen, touch pad |

**The graphics card does the drawing.** Shaders compute the position of every vertex, the darkening with distance (from
the tables of the game), transparency, the "glass" sprites, the reflecting floor and the sparks. Levels stay in graphics
memory, which is freed when they are left.

**The processor keeps the rules**: enemies, scripts, collisions and projectiles run at 50 steps a second, the same way on
every machine. It also computes the melting picture of the death screen and the pictures of the opening animation, where
each pixel depends on the one before.

## Known differences

- The CD audio music is not part of the Aminet release: levels have no music.
- Saved games use the engine's own format.
- Explosions throw sparks which the original did not have (`-Dgs.particules=off` removes them).
- The portable map fills in with the walls the player sees; the exact rule of the original was not found.
- The 19 levels load and are linked by their lifts, from level 1 to the ending, but the missions have not all been played
  from start to finish yet: please [report](../../issues) anything that blocks.

## Origin of the sources

No original source code was ever released. The port was written from the original program: its executable was
disassembled and studied, and its behaviour was checked by many tests. The engine is new Java code; not one byte of the
original program is included in this repository.

At run time the port reads the executable from the player's own files, for the data it holds: menu texts, tables and
pictures.

## Legal Notice & Game Assets

### Independent Engine Implementation

This project is an independent reimplementation of the *Genetic Species* engine, designed to reproduce the original
game's behavior on modern platforms.

The engine was written from the original program, through disassembly and behaviour tests (see
[Origin of the sources](#origin-of-the-sources)). It does not include or redistribute the original game's proprietary
source code or executables.

### Rights holders

The holders of the rights were researched in December 2026 (this is not legal advice):

- *Genetic Species* was developed by **Marble Eyes Development**, a Danish team of four: Per Bloksgaard, Martin Halberg,
  Tommy Damskov and Magnus Thielsen, with Simon Ravn and Zafar Iqbal. It was published in 1998 by **Vulcan Software
  Limited**. The terms of the publishing contract are not public.
- The licence that comes with the game names a single holder: "Genetic Species © 1995-1998. Marble Eyes Development. All
  Rights Reserved."
- **The team itself chose to release the full game**: Per Bloksgaard uploaded it to Aminet in June 2001, "as a final
  tribute to the Amiga community".
- That licence (`GS-Licence.Txt`) allows non-commercial use and free redistribution, but only of the complete, unmodified
  archives. The game is not in the public domain, and the licence says nothing about ports such as this one.
- Vulcan Software Limited still exists. No sign of any remaining right was found.

A request for permission for this non-commercial port, which carries no game data, is to be sent to Marble Eyes
Development; this README will be updated with its answer. Until then, any request for removal will be honoured without
argument.

### Original Game Files

This project requires original game files to run.

**Original game files are not included in this project**, neither in the repository, nor in the PC package, nor in the
APK.

The program downloads the archives only from Aminet, where the authors published them, only when the player asks for it,
and does not modify them. By using them, the player accepts the terms of `GS-Licence.Txt`.

Eloane Studio does not host, distribute, or provide unauthorized copies of copyrighted game assets.

### Screenshots

The screenshots in this README are taken from this port running, only to illustrate the project. The game's name, title,
graphics and all original assets shown remain the property of their respective authors and rights holders.

### Copyright & Trademarks

Genetic Species © 1995-1998 Marble Eyes Development, all rights reserved. All original game names, trademarks, graphics,
music, and other proprietary assets of *Genetic Species* remain the property of their respective copyright holders.

This project is an independent, unofficial implementation and is not affiliated with, endorsed by, or sponsored by the
original game's developers or publishers.

This project is strictly non-commercial; if a rights holder wishes it to be taken down, just open an issue or contact the
author.

### License

The code of this repository is under the [MIT license](LICENSE). It covers neither the game data, which this repository
does not contain, nor the Eloane Studio name and logo: see
[branding/LICENSE.md](https://github.com/guillaumemonet/amiga-port-kit/blob/main/branding/LICENSE.md) in amiga-port-kit.
The libraries shipped with the PC version are listed in [THIRD-PARTY.md](THIRD-PARTY.md).

### Preservation

The purpose of this project is to preserve the technical behavior and gameplay experience of classic video games while
making them accessible on modern systems.

The engine is provided for compatibility, preservation, and educational purposes.

## Credits

Original game: **Marble Eyes Development** (Per Bloksgaard, Martin Halberg, Tommy Damskov, Magnus Thielsen, with Simon
Ravn and Zafar Iqbal), published by **Vulcan Software** (1998). Java version:
**[Guillaume Monet](https://github.com/guillaumemonet)**, [Eloane Studio](https://studio.eloane.fr/en/). Start-up screen,
file search, import, download, display and sound: [amiga-port-kit](https://github.com/guillaumemonet/amiga-port-kit).
