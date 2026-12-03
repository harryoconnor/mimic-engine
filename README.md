# Mimic Engine

Mimic Engine is a Fabric mod for Minecraft: Java Edition 26.3 that plays the game in its own native engine. When the game starts, Mimic
Engine starts in its place: its own program runs the world, draws it and plays its sound, built to stay fast at long view distances.

## What you need

- **Windows 10 or 11, 64-bit (x64).** Mac and Linux are not supported yet: on them the mod says so and the normal game starts.
- **A graphics card with OpenGL 4.6**, and a processor with AVX2 (most made since 2015).
- **Minecraft: Java Edition 26.3** with **Fabric Loader** 0.16 or later. Mimic Engine reads the game's own files from your install, so
  you need to own the game.

## Install

1. Install Fabric Loader for 26.3 (https://fabricmc.net/use/installer/).
2. Put the `mimic-engine-VERSION.jar` into the Fabric profile's `mods` folder.
3. Start the Fabric profile from the launcher.

## How it starts

When the game launches, Mimic Engine shows its own title screen in place of vanilla's. Singleplayer and Multiplayer play in Mimic Engine.
The **Title screen** button closes Mimic Engine and starts the normal game, as it would start without the mod. Closing Mimic Engine's window
ends the game.

Everything Mimic Engine keeps is in one folder, `mimic-engine` in your game directory: the program (`mimic-engine/bin`, written out of the
jar and refreshed when a new version needs it), your worlds, its options and your skins. It reads the game's options once, the first time,
and never writes to the game's own saves or options.

## Multiplayer

You can play with other Mimic Engine players on the same version: one hosts from a world, the others join. Mimic Engine cannot join
vanilla servers, and vanilla players cannot join Mimic Engine games.

## Windows warnings

The program (`MimicEngine.exe`) is not code-signed, so Windows SmartScreen or your antivirus may warn about it the first time it runs. The
first time you host or join a game, Windows Firewall may ask whether to allow it on your networks.

## Reporting a bug

Open an issue on this repository's Issues page. Please include:

- what you did, what you expected, and what happened instead;
- the Mimic Engine version (bottom left of its title screen), your graphics card and your Windows version;
- a log if you can: turn on **Options > Engine Settings... > Logging**, make the bug happen again, and attach
  `mimic-engine/logs/latest.txt` from your game directory. If the game closed with an error, the launcher's log of that run helps too.

## Building the jar

The mod's Java source is in `src/`, and the prebuilt program in `program/` (its third-party notices in `program/NOTICES.txt`). With a JDK
21 or later and Fabric Loader for 26.3 installed:

    python tools/build.py              (build/mimic-engine-VERSION.jar)
    python tools/mod_test.py           (the jar's whole path, headless: the title screen drawn to build/modtest/title.png)

## Licence

All rights reserved: see `LICENSE`.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
