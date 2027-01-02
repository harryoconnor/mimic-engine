# Mimic Engine

Mimic Engine is a mod for Minecraft: Java Edition 26.4 that plays the game in its own native engine. When the game starts, Mimic Engine
starts in its place: its own program runs the world, draws it and plays its sound, built to stay fast at long view distances.

**Download:** the latest release is on the [Releases page](https://github.com/harryoconnor/mimic-engine/releases/latest). What changed in
each release is in the [changelog](CHANGELOG.md).

**Support:** Mimic Engine is free. To support it, follow its development and vote on new features, join the
[OldSchoolData Patreon](https://www.patreon.com/cw/OldSchoolData).

## Which file do I download?

A release has four files. Each one's name says what it is for:

| Your computer | The file whose name ends in |
|---|---|
| Windows | `-windows.jar` |
| Windows, on a processor without AVX2 | `-windows-older-cpus.jar` |
| Linux | `-linux.jar` |
| Linux, on a processor without AVX2 | `-linux-older-cpus.jar` |

Most people want the first one. AVX2 is in Intel Core processors since 2013 and AMD processors since 2015; most Pentiums and Celerons
before 2020 have not got it. If you are not sure, take the file for your system without `older-cpus`: if your processor needs the other
one, Mimic Engine says so when it starts, and nothing is harmed.

The rest of the name gives both versions: `mimic-engine-0.2-minecraft-26.4-windows.jar` is Mimic Engine 0.2 for Minecraft 26.4. A file
for 26.4 works on 26.4.1 too.

## What it does

- **See much further.** In **Options > Mimic Engine Settings... > View Distance**, the Render Distance goes far past the game's 32 chunks:
  up to 2,048 chunks, and with the **Horizon** on, out to **The World's Edge** - the whole world, as far as its border. The **Far Lands**
  draw distant land in less and less detail so a long view stays fast, and the Horizon fills the view past the land generated so far with
  a quick sketch of the world worked out from its seed, replaced by real land as it is generated.
- **Round Planet.** A switch in the same settings curves the world down into a planet, with its size on a slider.
- **Minigames**, from the title screen's Minigames button. Each is a fresh world, or a quick trial:
  - **Elytra Mode**: the elytra worn, a rocket that is never used up, a spyglass and the Dimension Swap to hop between the Overworld,
    the Nether and the End.
  - **Mob Thrower**: Elytra Mode with an egg that throws mobs - any kind, 1 to 100,000 where it breaks.
  - **Redstone Lab**: Elytra Mode with an egg that builds redstone machines of any size.
  - **Mob Collage**: Elytra Mode with an egg that lays a picture out on the ground as up to 100,000 mobs.
  - **Projection Mode**: Elytra Mode with a World Lens that bends the world - Round Planet, Hollow World, Tube World, Fold, Swirl, Ripples,
    Towering and Möbius - and a Bend Dial: hold right-click and drag the mouse to change the bend as you fly.
  - **Creeper Chaos**: survival with a silly number of creepers, everywhere, day and night. Beat the game.
  - **Mob Multiplier**: survival with every mob the game brings, as many times over as you like, up to 10,000.
- **Multiplayer** with other Mimic Engine players (see "Multiplayer" below).

## What you need

- **Windows 10 or 11, or Linux**, 64-bit (x64). Mac is not supported: on a Mac the mod says so and the normal game starts.
- **A graphics card with OpenGL 4.6.**
- **A processor with AVX2** for the main download, or with SSE4.2 (Intel Core since 2008, AMD since 2011) for the `older-cpus` one.
- **Minecraft: Java Edition 26.4 or 26.4.1.** Mimic Engine reads the game's own files from your install, so you need to own the game.
- **A mod loader:** Fabric Loader 0.16 or later, Quilt, NeoForge or Forge. The same file works with all four.
- **A Minecraft account that owns Java Edition**, signed in to your launcher (see "Your account" below).
- **Java:** nothing to install, your launcher brings its own. If you've set your own Java in the launcher, it must be Java 25 or newer, the
  same as Minecraft 26.4 needs.

On Linux the program needs the GNU C library (glibc) 2.34 or newer: Ubuntu 22.04, Debian 12, Fedora 35, anything made from Red Hat 9,
and whatever is newer. On an older or a different Linux (Alpine, NixOS), a launcher installed from Flathub, such as Prism Launcher, brings
its own and Mimic Engine runs in it. There is no controller support yet.

## Install

1. Install a mod loader for Minecraft 26.4 or 26.4.1, if you have none: [Fabric Loader](https://fabricmc.net/use/installer/) is the one
   Mimic Engine is tested with most.
2. Download the file for your computer from the [Releases page](https://github.com/harryoconnor/mimic-engine/releases/latest) (see "Which
   file do I download?" above) and put it into that profile's `mods` folder.
3. Start the profile from your launcher.

**Launchers.** The official launcher, Prism Launcher, the Modrinth App (with its sandbox on or off) and Lunar Client are known to work.
Other launchers that start the game the usual way should work too; if yours does not, please open an issue.

**Updating.** Take the old Mimic Engine file out of the `mods` folder when you put the new one in.

## How it starts

When the game launches, Mimic Engine shows its own title screen in place of vanilla's. Singleplayer and Multiplayer play in Mimic Engine.
The **V** button (Vanilla Minecraft, in the row of small buttons) closes Mimic Engine and starts the normal game, as it would start without
the mod. Closing Mimic Engine's window ends the game, and so does your launcher's Stop button: the world is saved first.

The first time a new version starts it takes a few seconds longer: Mimic Engine reads what it needs to know about blocks, items and mobs
from your own copy of the game, using the Java your launcher already runs the game with. None of the game's data is in the download.

Everything Mimic Engine keeps is in one folder, `mimic-engine` in your game directory: the program (`mimic-engine/bin`, written out of the
jar and refreshed when a new version needs it), your worlds and its options. It reads the game's options once, the first time,
and never writes to the game's own saves or options.

## Your account

Mimic Engine plays with the account your launcher signed in. There is no separate login: the launcher's session is handed to the program (never
written to a log or a command line), and the program checks it with Mojang's own services while the title screen shows:

- **Ownership**: the account must own Minecraft: Java Edition (or have it through Game Pass). If it doesn't, or the launcher's sign-in isn't
  accepted, the title screen says what's wrong when you press Singleplayer, Multiplayer or Minigames. The V button still starts the normal game.
- **Your skin**: your account's skin, model (Classic or Slim) and cape are worn automatically: in your hand, in third person, and for other
  players. Change them the usual way, in the launcher; Mimic Engine picks them up the next time it starts.
- **Offline play**: the first check needs the internet. After that Mimic Engine remembers your account on this computer and plays offline
  too, like the launcher's offline mode. With internet, the check runs again in the background at each launch, so you never wait for it.
- **Account settings**: if your Microsoft account doesn't allow multiplayer (family settings) or is banned from multiplayer, the Multiplayer
  button is greyed out, as in the normal game. If it doesn't allow chat, other players' chat is hidden and you can't send messages on a
  server (commands still work), as in the normal game. A suspension or a name or skin that isn't allowed is shown once when the game starts.
- **Launcher settings**: a launcher that turns multiplayer or chat off for the game (its `--disableMultiplayer` and `--disableChat`) turns
  them off in Mimic Engine too.

Mimic Engine contacts only Mojang's services (api.minecraftservices.com, sessionserver.mojang.com, api.mojang.com, textures.minecraft.net),
the same ones the game uses, or the addresses your launcher gives the game in their place. What it remembers is in `mimic-engine/account`.

## Multiplayer

You can play with other Mimic Engine players on the same version: one hosts from a world, the others join. Windows and Linux players
can play in the same game, and so can the downloads for older processors. Mimic Engine cannot join vanilla servers, and vanilla players
cannot join Mimic Engine games.

It works like the normal game's own multiplayer:

- **Accounts at the join**: a player joining is checked with Mojang's session service and known by their account, wearing their own skin
  as Mojang signed it. The connection is encrypted. As with the normal game's Open to LAN, a player whose account can't be checked still
  joins under an offline name - unless the host has banned someone or turned the whitelist on: then only checked accounts get in.
- **Secure chat**: each message is signed with your account's key and checked by everyone who receives it. Not Secure and Modified marks,
  and Options > Chat Settings > Only Show Secure Chat, work as in the normal game.
- **Other Players** (P): hide a player's chat for this session. Players you have blocked on your Microsoft account are hidden too.
- **Reporting**: report a player's chat, skin or name to Mojang from Other Players, as in the normal game.
- **Your world as a server**: the host has the server's commands - `/op`, `/deop`, `/kick`, `/ban`, `/ban-ip`, `/banlist`, `/pardon`,
  `/pardon-ip`, `/whitelist`, `/save-all`, `/save-on`, `/save-off`, `/setidletimeout` and `/stop`. The lists are kept in `mimic-engine`
  in the game's own file formats, so a ban holds in every world you host.

## The Narrator

Ctrl + B turns the Narrator on and cycles its modes, as in the normal game: menus, chat, signs, books and game messages are read aloud.
A screen reader such as NVDA is told what is on screen as well.

## Windows warnings

The program (`MimicEngine.exe`) is not code-signed, so Windows SmartScreen or your antivirus may warn about it the first time it runs. The
first time you host or join a game, Windows Firewall may ask whether to allow it on your networks.

On a Windows 11 PC with Smart App Control turned on, Mimic Engine may not start: Windows blocks a program that is neither code-signed nor
already known to it, and offers no way to allow just the one. (Windows Security, App & browser control, says whether it is on.)

## Reporting a bug

Open an issue on this repository's Issues page. Please include:

- what you did, what you expected, and what happened instead;
- the Mimic Engine version (bottom left of its title screen) and which of the four files you use, your graphics card, and your Windows
  version or Linux distribution;
- a log if you can: turn on **Options > Mimic Engine Settings... > Logging**, make the bug happen again, and attach
  `mimic-engine/logs/latest.txt` from your game directory. It names your graphics card, its driver and your settings; it leaves out your
  computer's user name and other players' internet addresses; Minecraft player names and world names are in it. If the game closed with
  an error, the launcher's log of that run helps too, but look through it before you post it: a launcher's log can show your user name.

## Building the jar

The mod's Java source is in `src/`, and the prebuilt Windows program in `program/` (its third-party notices in `program/NOTICES.txt`). With
a JDK 21 or later (25 to run the game) and a mod loader installed:

    python tools/build.py              (build/mimic-engine-ENGINE-minecraft-GAME-windows.jar)
    python tools/mod_test.py [--mc DIR] (the jar's whole path, headless: the title screen drawn to build/modtest/title.png)

## Licence

All rights reserved: see `LICENSE`.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
