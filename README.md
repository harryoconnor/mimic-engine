# Mimic Engine

Mimic Engine is a Fabric mod for Minecraft: Java Edition 26.4 that plays the game in its own native engine. When the game starts, Mimic
Engine starts in its place: its own program runs the world, draws it and plays its sound, built to stay fast at long view distances.

**Download:** the latest jar is on the [Releases page](https://github.com/harryoconnor/mimic-engine/releases/latest).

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

- **Windows 10 or 11, 64-bit (x64).** Mac and Linux are not supported yet: on them the mod says so and the normal game starts.
- **A graphics card with OpenGL 4.6**, and a processor with AVX2 (most made since 2015).
- **Minecraft: Java Edition 26.4** with **Fabric Loader** 0.16 or later. Mimic Engine reads the game's own files from your install, so
  you need to own the game.
- **A Minecraft account that owns Java Edition**, signed in to your launcher (see "Your account" below).

## Install

1. Install Fabric Loader for 26.4 (https://fabricmc.net/use/installer/).
2. Download the jar from the [Releases page](https://github.com/harryoconnor/mimic-engine/releases/latest) and put it into the Fabric
   profile's `mods` folder. A release's name gives both versions: `mimic-engine-0.1.5+26.4.jar` is Mimic Engine 0.1.5 for Minecraft 26.4.
   Use the one made for your game's version.
3. Start the Fabric profile from the launcher.

## How it starts

When the game launches, Mimic Engine shows its own title screen in place of vanilla's. Singleplayer and Multiplayer play in Mimic Engine.
The **V** button (Vanilla Minecraft, in the row of small buttons) closes Mimic Engine and starts the normal game, as it would start without
the mod. Closing Mimic Engine's window ends the game.

Everything Mimic Engine keeps is in one folder, `mimic-engine` in your game directory: the program (`mimic-engine/bin`, written out of the
jar and refreshed when a new version needs it), your worlds and its options. It reads the game's options once, the first time,
and never writes to the game's own saves or options.

## Your account

Mimic Engine plays with the account your launcher signed in. There is no separate login: the launcher's session is handed to the program (never
written to a log or a command line), and the program checks it with Mojang's own services while the title screen shows:

- **Ownership**: the account must own Minecraft: Java Edition (or have it through Game Pass). If it doesn't, or the launcher's sign-in isn't
  accepted, the title screen says what's wrong when you press Singleplayer, Multiplayer or Minigames. The V button still starts the normal game.
- **Your skin**: your account's skin and model (Classic or Slim) are worn automatically: in your hand, in third person, and for other players.
  Change it the usual way, in the launcher; Mimic Engine picks it up the next time it starts.
- **Offline play**: the first check needs the internet. After that Mimic Engine remembers your account on this computer and plays offline
  too, like the launcher's offline mode. With internet, the check runs again in the background at each launch, so you never wait for it.
- **Account settings**: if your Microsoft account doesn't allow multiplayer (family settings) or is banned from multiplayer, the Multiplayer
  button is greyed out, as in the normal game. If it doesn't allow chat, other players' chat is hidden and you can't send messages on a
  server (commands still work), as in the normal game. A suspension or a name or skin that isn't allowed is shown once when the game starts.
- **Launcher settings**: a launcher that turns multiplayer or chat off for the game (its `--disableMultiplayer` and `--disableChat`) turns
  them off in Mimic Engine too.

Mimic Engine contacts only Mojang's services (api.minecraftservices.com, sessionserver.mojang.com, api.mojang.com, textures.minecraft.net),
the same ones the game uses. What it remembers is in `mimic-engine/account`.

## Multiplayer

You can play with other Mimic Engine players on the same version: one hosts from a world, the others join. Mimic Engine cannot join
vanilla servers, and vanilla players cannot join Mimic Engine games.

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

## Windows warnings

The program (`MimicEngine.exe`) is not code-signed, so Windows SmartScreen or your antivirus may warn about it the first time it runs. The
first time you host or join a game, Windows Firewall may ask whether to allow it on your networks.

## Reporting a bug

Open an issue on this repository's Issues page. Please include:

- what you did, what you expected, and what happened instead;
- the Mimic Engine version (bottom left of its title screen), your graphics card and your Windows version;
- a log if you can: turn on **Options > Mimic Engine Settings... > Logging**, make the bug happen again, and attach
  `mimic-engine/logs/latest.txt` from your game directory. If the game closed with an error, the launcher's log of that run helps too.

## Building the jar

The mod's Java source is in `src/`, and the prebuilt program in `program/` (its third-party notices in `program/NOTICES.txt`). With a JDK
21 or later (25 to run the game) and Fabric Loader installed:

    python tools/build.py              (build/mimic-engine-VERSION.jar - VERSION is Mimic Engine's and the game's, as 0.1+26.4)
    python tools/mod_test.py [--mc DIR] (the jar's whole path, headless: the title screen drawn to build/modtest/title.png)

## Licence

All rights reserved: see `LICENSE`.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
