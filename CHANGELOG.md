# Changelog

What changed in each public release of Mimic Engine, newest first. A release is named by both versions: "0.2 for Minecraft 26.4" is
Mimic Engine 0.2, made for Minecraft: Java Edition 26.4 and its hotfixes.

## 0.2 for Minecraft 26.4 (2026-12-31)

The biggest release so far: Mimic Engine now runs on Linux, on older processors, with every major mod loader and in the launchers people
asked for.

### Highlights

- **Linux.** Mimic Engine now has its own Linux build (64-bit), checked on NVIDIA, Intel and AMD graphics and on Ubuntu, Fedora, Debian,
  Arch, openSUSE and AlmaLinux. Wine is no longer needed.
- **Older processors.** A second download runs on processors without AVX2, back to Intel Core from 2008 and AMD from 2011. It makes the
  same worlds and plays in the same multiplayer games.
- **NeoForge, Forge and Quilt** as well as Fabric. One file works with all four.
- **More launchers.** The Modrinth App (with its sandbox on or off), Lunar Client and Prism Launcher now work, alongside the official
  launcher. Other launchers that start the game the usual way should work too.
- **Minecraft 26.4.1** is supported, and the mod is built to carry on working when Mojang releases another 26.4 hotfix.
- **The Narrator.** Ctrl + B turns it on, as in Minecraft: menus, chat, signs, books and game messages are read aloud, and screen readers
  such as NVDA are told what is on screen.
- **Faster to start.** Everything is loaded about half a second after the launch on our test PCs, where it took about a second.
- **Faster to draw.** About 10% more frames in a fast flight on an RTX 3080, 7% on a Radeon built into the processor, and far fewer
  long frames on Intel laptop graphics.
- **None of Minecraft's own data is in the download any more.** The first time it starts, Mimic Engine works out what it needs from
  your own copy of the game. That takes a few seconds, once.

### Also new

- **The mouse** is captured and released the way Minecraft does it. This fixes the mouse not working in play for some people, and the
  click that brings the window back no longer swings the camera.
- **Take Damage** in the minigames. Survival, Hardcore and `/gamemode survival` now hurt in Elytra Mode, Mob Thrower, Redstone Lab, Mob
  Collage and Projection Mode. "No Damage" is still there as its own choice, and a switch in Minigame Settings changes it in play.
- **Capes** are drawn, **player heads** show their owner's skin, and mannequins wear the skin of the profile they are given.
- **Riding in multiplayer** is smooth for the rider: boats, horses, camels, pigs, striders and happy ghasts move on your own PC, as in
  Minecraft, not a moment late from the host.
- **Banners** show their pattern from the moment they are placed.
- **F1** now hides the HUD without hiding the chat, the inventory or any other open screen.
- **The loading screen's map** fills in while the last of the world's start is prepared, so you can see it working.
- **A launcher's Stop or Close Game button** now saves the world and closes Mimic Engine, where it used to play on.
- **Worlds from before** open as they always did. A fault that would have refused every older world was found and fixed before any
  release had it.
- **Graphics cards.** On a PC with two graphics cards the fast one is used. Built-in graphics start with settings that suit them.
- **Clearer messages when something stops it starting**: a missing DLL, Windows Smart App Control, an antivirus, the wrong download for
  your system or processor, or a Linux it cannot run on. Each now says what happened and what to do.
- **Logs made for posting.** `mimic-engine/logs/latest.txt` always names your graphics card, its driver and your settings, and leaves
  out your Windows user name. A crash that could freeze the game with no message now shows its message.
- If your graphics card ever draws no mobs at all, the game notices, tries the likely fix and tells you.

### And more than 150 smaller fixes

Most of the work since 0.1.6 went into running Mimic Engine and Minecraft side by side and fixing whatever differed, and into
measuring where time goes. More than 150 fixes came out of it. A few of them:

- Endermen in the End no longer teleport away every few moments, and one you have angered stays angry.
- Zombie sieges come to villages, as they do in Minecraft. Before, none ever did.
- Custom potions keep their colour, name and effects.
- A falling block no longer disappears for an instant as it lands, and a piston's blocks no longer blink as it starts to move.
- A fishing hook no longer vanishes when its owner changes dimension.
- Lightning bolts strike the block they land on and can be targeted by commands like any other entity.
- Guardians' beams, the creaking and its heart, and ghastlings behave as in Minecraft.
- Your pets stay yours while you spectate, and you are told when one dies in another dimension.
- Walls of more than two thousand framed maps draw correctly.
- A sign's text, a banner's flag and the food on a campfire appear and disappear together with their block.
- Far old growth spruce forests are no longer spotted with bright teal.
- With a Chinese, Japanese or Korean input method on, its keys are taken only while you are typing in a text box, so the other keys work as usual.
- An enchanted elytra glints, and a dyed banner keeps its colour in the hand and in an item frame.
- The crosshair reaches exactly as far as the held item does.
- The sky seen through leaves no longer flickers while you move.
- Mobs cost less to draw: a frame with a zombie or a villager in it is 10 to 16% shorter, and a hall of shields ten times cheaper.

### Playing together and your worlds

- Everyone in a multiplayer game needs 0.2. It does not play with 0.1.6 or earlier.
- The four downloads play together: Windows with Linux, and the ones for older processors with the main ones. They all make the same
  world from a seed.
- Worlds from 0.1.6 and earlier open and carry on.

### The four downloads

Each file's name says what it is for:

| File | For |
|---|---|
| `mimic-engine-0.2-minecraft-26.4-windows.jar` | Windows. Most people want this one. |
| `mimic-engine-0.2-minecraft-26.4-windows-older-cpus.jar` | Windows, on a processor without AVX2 (roughly: Intel before 2013, AMD before 2015, and most Pentiums and Celerons before 2020). |
| `mimic-engine-0.2-minecraft-26.4-linux.jar` | Linux. |
| `mimic-engine-0.2-minecraft-26.4-linux-older-cpus.jar` | Linux, on a processor without AVX2. |

If you pick the wrong one, nothing breaks: Mimic Engine tells you which file to get.

## 0.1.6 for Minecraft 26.4 (2026-12-17)

- Projection Mode is lit by the sun and the moon as the world bends, and its seas no longer show see-through bands.
- Raising the render distance no longer opens a hole in the land as the menus close.
- A bright square that could appear over a far lake is gone.
- Zombies walk into villages at night, as they do in Minecraft.
- The `team=` target selector in commands finds the players on that team.

## 0.1.5 for Minecraft 26.4 (2026-12-15)

The first public release.

- Projection Mode, a new minigame: fly while the World Lens bends the world into a planet, a tube, a fold and more.
- Faster drawing of mobs with see-through parts, most of all in big crowds.
- Better on laptops whose graphics share the computer's memory.
