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

### Every other change

Most of these came from running Mimic Engine and Minecraft side by side and fixing whatever differed, and from measuring where time
goes.

#### Mobs

- Endermen in the End no longer teleport away every few moments.
- An enderman you have angered in the End stays angry.
- Zombie sieges come to villages. Before, none ever did.
- Raids no longer stall at a small simulation distance: each wave arrives where mobs can move.
- A raider killed outside the simulation distance counts as killed, so the raid can end.
- A mob killed outside the simulation distance drops what it was carrying.
- Mobs reach and see you by your real height when you crouch or crawl, not as if you were always standing.
- A creaking freezes only for players near enough to watch it.
- A creaking heart wakes up when its logs are placed after it, or when one is broken and put back.
- A comparator beside a creaking heart follows its signal.
- Guardians leave bubbles as they swim, and flop about on land.
- Each guardian beam makes its own sound, with bubbles along the beam.
- A skeleton horse trap is sprung with a lightning bolt.
- A ravager's roar pushes you back even when you block it with a shield.
- Parrots and vexes no longer push you.
- Mobs no longer push you off a ladder.
- Sleeping villagers and foxes are pushed as in Minecraft.
- Your pets stay yours while you are a spectator.
- You are told when your pet dies in another dimension.
- Mobs keep track of their mate, parent, target or leader after one of them is teleported away.
- An allay picks up only the potion it was given, not every potion.
- Endermen, and players eating chorus fruit, no longer teleport into boats or land right against the world border.
- A parrot on your shoulder no longer imitates silent mobs.
- Using a villager spawn egg on a wandering trader opens its trades.
- Villagers no longer summon iron golems onto brittle ice.
- A dragon fireball no longer passes through whoever shot it.
- Fireballs, wither skulls and wind charges burst or disappear far above the build height.
- Crowded carts and boats count towards entity cramming, and players can be crammed too.
- Baby villagers asleep, baby goats in a long jump and baby camels sitting are drawn at baby size.
- Zombies, skeletons, piglins and other humanoid mobs show the elytra they wear.
- An enchanted elytra glints.

#### Moving, fighting and riding

- A hit knocks you back as far as it does in Minecraft. Before, it was about half.
- A wind charge that hits you launches you about ten blocks up. Before, it was under two.
- A bed used in the Nether, or a respawn anchor in the Overworld, hurts and throws you with its full force.
- Falling past a cobweb, a berry bush or powder snow breaks your fall, even if you only brush against it.
- Falling onto magma or into fire or lava hurts at once, not a tick late.
- Being pushed into the air no longer counts as a jump or makes you hungrier.
- The crosshair reaches exactly as far as the held item does, so a spear aims and shows its attack indicator correctly.
- You can no longer hit a mob through a wall when a command has raised your reach.
- A click just after crouching, standing up or starting to glide takes the block you are aiming at.
- When the graphics card is the limit, what you do with the mouse and keyboard reaches the screen a frame sooner.
- Speed, slowness, frost and soul speed change your field of view.
- An invisible player's empty hand no longer shows an arm.
- A turtle shell gives its ten seconds of Water Breathing.
- Drowning bubbles appear at your head, not at your feet.
- The screen is covered correctly when your head is inside a block, a slab or snow.
- You keep healing, and your effects keep running out, while the credits play.
- Fishing hooks no longer vanish when their owner changes dimension.
- A fishing hook stays in a mob or player that is teleported, and can still reel it in.
- A hooked player sees the hook in the right place.
- Experience from a fishing catch makes its sound as you collect it.
- Slim-armed players hold their items in the right place.
- A player using a spyglass is seen holding it to their eye.
- Arrows and bee stings stuck in slim arms sit in the right place.
- A horse's leap and a camel's dash go as far as in Minecraft.
- A camel makes its sound when it is ready to dash again.
- Untamed donkeys, mules and nautiluses, and baby pigs and striders, can no longer be steered.
- Pigs, striders and camels have their own sounds for putting on a saddle.
- You are on your mount a moment sooner after clicking it, and off it as soon as you get down.
- Getting off a mount under a low roof puts you beside it, not inside it or on its back.
- Getting off a mount no longer counts the drop from the seat as a fall.
- Riding a mob or vehicle that is teleported far away no longer throws you off.
- The camera stops swaying as you mount.
- A strider ride over lava counts correctly for the Feels Like Home advancement.
- A furnace minecart keeps its speed.
- A minecart that throws its rider off is no longer pushed by them.
- Minecarts and boats follow team collision rules.

#### Sleeping

- You can see your own body in the bed as you fall asleep.
- The camera lies at Minecraft's height, also on straw beds.
- The screen's fade lies under the chat, the Leave Bed button and the messages, not over them.
- "Respawn point set" is shown in the chat, where it was never seen before.
- A straw bed is used up when you leave it, and does not set your respawn point.
- Villagers sleep at the right height on straw beds.

#### Blocks and redstone

- A falling block no longer disappears for an instant as it lands.
- A piston's blocks no longer blink as it starts to move.
- Falling dripstone, icicles, sulfur spikes, scaffolding, suspicious sand and suspicious gravel are drawn. Before, only their shadow was.
- Barriers, heavy cores, mangrove roots, sculk shriekers and copper grates hold water when you place them in it.
- A conduit placed on land is no longer full of water.
- Potent sulfur is wet, dormant or active by what it is placed in and over.
- Cushions can be placed on grass, ferns and dry grass, and no longer pop off them.
- Sculk sensors hear what a player does a tick sooner, as in Minecraft.
- Vaults open a tick sooner, as in Minecraft.
- A trial spawner still counts its mobs when one is teleported away, so it no longer spawns extra ones.
- Hoppers notice chest boats and chest rafts that arrive after them.
- Daylight detectors stay off in dimensions with no sky.
- A lectern with an empty book no longer gives a redstone pulse.
- A furnace that is broken gives the experience it was holding.
- Taking something from a furnace teaches you its recipe.
- Lightning strikes the block it lands on.
- A Channeling trident thrown at a lightning rod powers it and cleans its copper.
- Breaking or pushing blocks in a waterfall no longer turns the falling water into sources.
- Gravel and water in newly loaded land no longer update twice.
- Water in newly made land carries on flowing where it should.
- Pistons, hoppers, beds and mob spawning stop at a world border that has been moved.
- Getting out of a boat, off a horse or out of bed no longer puts you past the world border.
- Nether portals and end gateways take you to the same place as in Minecraft.
- Banners in pillager outposts, woodland mansions and end cities have their patterns.
- Decorated pots in trial chambers have their sherds and what was inside them.
- Furnaces in ancient cities keep what they were cooking.
- Placed dragon heads and piglin heads have their proper pose.
- The cracks on a banner, an open chest lid or a swinging bell follow it as it moves.
- A sign's text, a banner's flag, a campfire's food and a spawner's mob appear and disappear together with their block.
- Campfires smoke as soon as they are lit, and stop as soon as they are put out.
- An enchanting table's book appears and disappears with its table.
- Rain on a lit campfire makes smoke, not splashes.
- Geysers can be heard on slow PCs.

#### Items, screens and sound

- Custom potions keep their colour, name, effects and duration.
- Tipped arrows from commands or imported worlds have their effect.
- A dyed banner keeps its colour in the hand, in an item frame and on the ground.
- Decorated pots show their own sides as items.
- Shields, tridents and other special items have their pictures in pop-ups, advancements and statistics, where they were blank.
- Tooltips hide the lines they are told to hide, and say "No Effects" on a potion that has none.
- Player heads no longer have an odd tooltip line about waypoints.
- The anvil's cost turns red or green as your levels change, and "Too Expensive!" is not shown in Creative.
- Reading or writing a book, and editing a command block, pause a world you are playing alone.
- A paused world still answers: statistics and the difficulty update while it is paused.
- "Time with World Open" counts paused time.
- Items you throw out of a menu count in the statistics.
- A mob you hit that is then killed by a command no longer counts as your kill.
- A container's name is shown in its own colours and style.
- The screens of a named villager or mount show its name.
- The dimming behind open screens is Minecraft's gradient, and the command block's screen is no longer blurred.
- Boss bars, the scoreboard, chat lines and the player list lie behind an open screen, not over it.
- The experience bar no longer stays over the locator bar after a respawn, a night's sleep or a change of dimension.
- The outline round the block you look at is hidden with F1, so screenshots no longer have a black box.
- F3 shows your real speed, 26.4's lines for water and lava, and no biome above the build height.
- What you are looking at updates at once after a teleport.
- The loading screen shows the Nether portal or the End's stars when you change dimension.
- The window can be made as small as in Minecraft.
- The last fifty commands you typed are kept for the next time you play.
- A second world opened in one session no longer shows the first one's chat, title or statistics.
- `/publish` works in the second world of a session.
- With a Chinese, Japanese or Korean input method on, its keys are taken only while you type in a text box.
- Italic text is drawn italic on signs, names and text displays.
- Glowing sign text keeps its outline as far away as in Minecraft.
- Creative mode plays Minecraft's creative music.
- Underwater music and sounds follow a spectator into and out of the water.
- The credits' music is not cut short, and stops when you close them.
- Items, arrows, boats and minecarts make a splash as they enter water, which can be heard and seen.
- Damage from thorns makes the normal hurt sound.
- A wither, a dragon's death or an opened end portal in another dimension is heard at full volume, as in Minecraft.

#### Commands and map making

- Commands work in the Nether and the End before anyone has been there.
- `/locate` in another dimension gives its answer.
- `/kill` on the ender dragon removes it and ends the fight.
- Lightning bolts can be found, tagged, moved and removed by commands, like any other entity.
- Every kind of entity keeps its custom name.
- A named area effect cloud shows its name.
- Teleports, effects and game mode changes from commands are noticed by mobs in the same tick.
- `/data get` on a player shows everything Minecraft shows.
- `/data` says and reads an item's components the way Minecraft does.
- `/data merge` on a mob takes effect on its age, its memories and the way it faces.
- `/data` can read and change a comparator.
- `/item` and `/loot` put items into blocks by each block's own rules.
- `/item` on a player's armour makes the equip sound, and refuses what cannot be worn there.
- Creepers keep the `Fuse` and `ExplosionRadius` they are given.
- `/attribute` base values survive a death.
- A mob given a scale is drawn, hit and ridden at that size.
- A player given a scale is hurt by walls, picks up items and tramples farmland at that size.
- The `mob_drops` and `entity_drops` game rules also stop experience from breeding and the dragon, turtle scutes, panda slime and leads.
- `/tick freeze` freezes the picture too: smoke, rain, petals and spores stop where they are.
- Frozen mobs no longer push you.
- Arrows and tridents made with `/summon` can be picked up, and a trident hits with a trident's sound.
- Imported firework rockets keep their colours, and imported signs keep plain lines of text.
- Dropped items follow Minecraft's rules for which stacks may merge.
- `/particle` spreads particles by the distance you give. They could be thrown hundreds of blocks away.
- `/particle` and `/summon` read block states in 26.4's form.
- Any block can be summoned as a falling block and is drawn.
- A text display seen from behind is no longer drawn mirrored.
- Overlapping text displays are drawn in the right order.
- Shields, tridents, spyglasses and spears in item displays look as they do in Minecraft.
- Small armour stands are drawn. Before, they were not there at all.
- Invisible armour stands keep their armour and held items without showing the stand.
- Armour stands and mannequins show an elytra.
- Mannequins show their description under their name.
- Mannequins hide the skin layers they are told to hide.
- Mannequins hold items in their main hand, left or right, and lie down in the sleeping pose.
- Arrows and bee stings stick in mannequins.
- Glowing mobs keep their outline when they are completely behind a wall.
- An invisible glowing sheep, slime, mooshroom or snow golem has its whole outline.
- A leash no longer disappears when the mob on it is out of sight.
- A framed item's name is shown in the right place.
- A spectator stays with a mob that is teleported far away.
- An unnamed villager is named by its profession in command messages.
- Loot tables handle `limit_count` and groups of one entry as 26.4 does.
- The End's flashes follow the End's own clock, so commands can stop them.

#### How the world looks

- The sky seen through leaves no longer flickers while you move.
- Gaps of sky at cliffs, where near land meets far land, are closed. They showed most in Amplified worlds.
- Far old growth spruce forests are no longer spotted with bright teal.
- Tiny sparkles of sky in far land are gone.
- Far beaches no longer have a dark strip where they meet the sea.
- Holes in the land with Far Lands From set to 8 to 10 chunks are gone.
- Pale streaks in the sea, far away or while a new world loads, are gone.
- The bed under a frozen sea is no longer too bright while a world loads.
- Far arches and overhangs no longer have specks of sky in them.
- Land at the edge of the loaded world no longer turns dark after you reopen the world.
- When the graphics memory is full, land that is on screen stays there.
- Big builds of stained glass are drawn in the right order from front to back.
- Walls of more than two thousand framed maps draw correctly.

#### Multiplayer

- Something built far away while a friend watches appears whole in about a minute. It could stay half built for much longer.
- A friend next to a very busy redstone build sees nearby changes in about a second, where it could take many.
- A friend on a poor connection sees much more of a big TNT blast.
- A friend on a poor connection loads a big build sooner after being teleported to it.
- Falling blocks fall smoothly for a friend on a poor connection.
- Land that a friend comes back to is lit correctly.
- Mobs push a friend exactly as much as they push the host.
- A friend stands up as soon as the night is over.
- A friend can leave a bed in the second world you open in a session.
- A sneaking friend's name is dimmed when they hold sneak, also while flying.
- A crouching, crawling or resized friend has their name and hitbox at the right height.
- F3 + B draws each friend's hitbox once, not twice.
- A sprinting spectator no longer kicks up dust, and a burning one no longer shows flames.
- Friends see the host's skin even when Mojang's services are slow.
- When Mojang's services do not answer, a join waits about 5 seconds for them, where it could wait 11.
- Your chat still goes through if your PC's clock is set back during a game.
- Moving mobs, names, armour stands and end crystals send far less data.
- Boats, minecarts and dropped items in water send far less data.
- Arrows, fireballs, rockets and the ender dragon send far less data.
- Particles from potion effects, endermen, blazes and glow squid are made on each player's own PC, not sent.
- A friend opening a chest full of filled shulker boxes no longer floods the connection.

#### Faster

- A frame with a zombie or a villager in it is 10 to 16% shorter.
- A hall of shields is ten times cheaper to draw.
- Working out which mobs to draw costs less.
- Improved Fog costs less at high resolutions.
- Being under water, or blind, costs less: land hidden by the fog is not drawn.
- Rain and snow cost less.
- Campfire smoke and other particles behind you cost almost nothing.
- Signs, text displays and name tags cost less to draw.
- Names behind the camera are no longer drawn.
- Walls of framed maps cost less, most of all when you look away from them.
- Firework shows no longer slow the frame.
- The first boss bar, sign or book you see no longer causes a small hitch.
- Going through a portal no longer has a long frame at a high render distance.
- The one slow frame early in a fast flight is gone.
- Flowing water costs about a quarter of what it did in a big flood or drain.
- Big piston builds, large sheets of redstone dust, hoppers and crafters cost less.
- Dropped items, falling sand, minecarts and arrows cost less in large numbers.
- Mobs in fenced pens cost less.
- Leaves decaying after a forest is cut down cost less.
- Explosions cost less, and a thousand withers can spawn at once in under half the time.
- A high `random_tick_speed` costs much less in rain.
- Commands that run on thousands of entities are several times faster.
- `/data` and `execute store` on entities are faster.
- Commands that report on thousands of entities no longer cause such a long pause.
- The first autosave after passing many villages no longer stops the world for seconds.
- The longest pause while many players fly fast over new land is about 40% shorter.
- The running world uses about a fifth less processor time when little is happening in it.
- Nether land is made about a quarter faster, and End land is faster too.
- In the Nether and the End your PC comes to rest when you stand still, where it could keep working for hours.
- Ocean monuments are made about ten times faster, and maps fill in faster.
- On a processor with four threads the view fills in 6.9 seconds, where it took 10.5.
- The first world you open on a new PC opens sooner.
- A wait of up to 1.5 seconds that held up about one launch in four is gone.
- On NVIDIA cards the prepared shaders are kept in Mimic Engine's own folder, so a launcher's sandbox no longer makes every start slow.

#### Memory and disk

- Less memory is set aside at the start: over 300 MB less at a render distance of 8.
- About 190 MB that sat unused in quiet play and on the title screen is given back.
- Coming back from a long trip leaves about 500 MB less in use.
- Lowering the render distance gives its graphics memory back.
- The pictures of special items take 76 MB less graphics memory.
- When a large crowd of mobs dies, its memory is given back at once and without a hitch.
- Villagers take about a third less memory.
- Closing a world frees everything it used, the Nether and the End too.
- Memory grows more slowly in long sessions, for the host and for friends.
- Flying over new land reads about 40% less from the disk, and saving writes less to it.
- A power cut just after a save is less likely to damage the world's files.

#### Crashes and stops

- Using bone meal on a potted sapling while sneaking, or from a dispenser, no longer ends the game.
- Carrying dozens of shulker boxes full of written books no longer ends the game.
- Thousands of named entities close together no longer freeze the world for minutes.
- A world with many players flying fast in different directions no longer stops with an error.
- A block falling more than 30 million blocks out no longer ends the game.
- A rare crash in long sessions, found beside a busy redstone farm, is fixed.
- A fault that could crash the game as you respawn without a bed is fixed.
- A fault that could crash the game as a world closes is fixed.
- Opening a world that is already open in another copy of Mimic Engine says so, where it used to stop partway.

### Playing together and your worlds

- Everyone in a multiplayer game needs 0.2. It does not play with 0.1.6 or earlier.
- The four downloads play together: Windows with Linux, and the ones for older processors with the main ones. They all make the same
  world from a seed.
- Worlds from 0.1.6 and earlier open and carry on.

### The four downloads

Each file's name says what it is for:

| File | For |
|---|---|
| `mimic-engine-0.2-minecraft-26.4-windows.jar` | Windows. |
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
