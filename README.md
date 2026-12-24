<div align="center">

<img src="src/main/resources/assets/tripleaddons/icon.png" width="160" alt="TripleAddons logo">

# TripleAddons

*To prove that not all AI mods are shit.*

A Hypixel SkyBlock mod for dungeons and quality of life.

**Fabric · Minecraft 26.2 and 26.3**

[Download](../../releases/latest) · [Changelog](CHANGELOG.md) · [Report a bug](../../issues) · Discord: soon

</div>

## Made with AI, and with people

The code of this mod is written with AI, but nobody pressed a button and uploaded what came out. Good prompts, reviews and feedback from people who play dungeons decide what goes in, what gets redone and what gets thrown away. That is the work that makes the difference.

## Two versions

Install only one of them. They use the same settings, so you can change whenever you want.

| | TripleAddons | TripleAddons Cheater |
|---|---|---|
| Starred mobs, bats and bosses | Only with no walls in between | Also through walls |
| Rooms nobody has found yet on the map | No | Yes, with *Full map* |
| Wrong clicks in the terminal menu | Sent, like in the normal menu | Not sent |
| Everything else | Yes | Yes |

**Hypixel can ban you for using the cheater version.** It doesn't play for you either: it only shows more.

## Features

### Dungeons
- **Live score** with the secrets you still need for 300, plus popups and party messages at 270 and 300.
- **Dungeon map** with room states, player heads and run info. Every room color can be changed.
- **Starred mob highlight** with separate colors for mini-bosses and Fels. It also marks the invisible ones, like Shadow Assassins.
- **Puzzle solvers** for the ten puzzle rooms, with times and best times. They show the answer and click nothing.
- **Mask and pet timers** for Bonzo's Mask, Spirit Mask and Phoenix.
- **Profit tracker** for the chests you open, with drops, costs, and profit per hour and per run.
- **Croesus and reward chest menus** that sort the chests by profit before you open them.
- **Lag detector** that shows when the server stops and how much time it took from your run.
- **Bat tracer** and **blessings** display.

### Floors 4, 5 and 6
- **Livid solver** that marks the real Livid in his own color, with his health over him, and a timer for when he can be hurt.
- **Thorn helper** with the kills and time until the Spirit Bear, and where the Spirit Bow is.
- **Terracotta timer** with the time until each one comes back.

### Floor 7
- **Terminal menu** that shows only what you have to click, as filled plates or thin lines. Eight ready-made looks with their colors, effects and sounds, or make your own.
- **Terminal practice**: the six terminals one after another, with your best times and the ping you want to try.
- **Melody message** that tells your party how far you are, in your own words (off by default).
- **Boss timers** for Storm's pad, pillar and lightning, Goldor's hits, and the start of each phase.
- **Simon Says solver** with the buttons in order, and **I4 helper** with the block to shoot, where to aim and what is already hit.
- **Gate marker** that shows, on the gate itself, that nobody has destroyed it yet.
- **King relic** with a message when the relics appear, your cauldron and your best times.
- **Dragon timers** that show when each dragon spawns and when to spray, based on your class.
- **Ice Spray timer**, kill areas, outlines and health for every dragon.
- **P3 stats** with the terminals, devices and levers each player did, and an alert when I4 is done.
- **I hate diorite**, which turns the pillars into colored glass.

### Runs
- **Live splits** compared to your personal best or your best segments.
- **Run history** for every floor, saved on your computer.
- **Run recap** when the run ends: rooms, secrets, terminals and deaths of each player, and a map with who cleared each room.

### Party and Discord
- **Player info** when someone joins your party: their time, runs, secrets and the main items they don't have.
- **Shitterlist**: the players you add to your blacklist are kicked when they join your party. You can copy it for a friend and add theirs to yours.
- **Greeting and farewell** messages for Party Finder groups.
- **Party Finder menu**: the dungeon parties in a simple list, with the classes each one needs. The ones that need yours go first.
- **Chat commands** like `!warp`, `!f7`, `!dt` or `!pb`, and who can use each one.
- **Chat faces**: write `o/` or `:cat:` and the face is sent. You can add your own.
- **Requeue** with a key, or by itself when the run ends (off by default).
- **Discord webhook** for your best chest drops and blacklist changes.

### Visual
- **Block overlay**: the block you are looking at, with your own outline and fill colors.
- **Etherwarp block**: the block you would go to, or the one that stops you, and your own sound when you go.
- **Spring Boots**: where the jump you are charging ends, and if it's enough for the ledge you look at.
- **Ragnarock**: the Strength you get from yours and how long it lasts.
- **Gyro area**: what the Gyrokinetic Wand would pull, following the floor, and its cooldown.
- **No front camera**, so changing the camera skips the view that looks at your face.
- **Your name**: your own text and colors for your name (fades, rainbow, class color), in the chat, the tab list and over your head.
- **Your cape**: one of the mod or any file of yours, also animated.
- **Other players**: share the colors of your name with other players who have the mod, and see theirs. Your size and a cape of your own are seen by the others if the author of the mod gives you access. Nothing is shared until you say so.
- **Your size**: bigger, smaller, taller or wider. Your hitbox stays the same.
- **Mage beam**: your own shape and colors for the beam.
- **Slot links**: shift click a slot of your inventory to swap it with the hotbar slot linked to it.
- **Room cleared alert**: when all the starred mobs of your room are dead, with the secrets left.
- **Custom skies**: night, a procedural galaxy or your own pictures.
- **Fullbright**, with a level, a key and the option to have it only in dungeons.
- **Auto sprint**: sprint without holding the key, only in dungeons if you want.
- **No fire overlay**.

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for Minecraft 26.2 or 26.3.
2. Download [Fabric API](https://modrinth.com/mod/fabric-api) and [Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin).
3. Download TripleAddons from [Releases](../../releases/latest): `tripleaddons-<version>.jar`, or `tripleaddons-cheater-<version>.jar` for the cheater version. Never both.
4. Put the three `.jar` files in your `mods` folder and start the game.

## Getting started

Type `/ta` to open the menu. Everything can be changed from there, and the search box finds any option (Ctrl + F).

| Command | What it does |
|---|---|
| `/ta` | Opens the menu |
| `/ta hud` | Moves and resizes the HUD |
| `/ta terminals` | Practices terminals |
| `/ta add <name> [reason]` | Adds a player to your blacklist |
| `/ta remove <name>` | Removes a player from your blacklist |
| `/ta blacklist copy` | Copies your blacklist, to send it to somebody |
| `/ta blacklist import` | Adds the blacklist you have copied to yours |
| `/ta player <name>` | Shows the dungeon data of a player and your runs together |
| `/ta pb [floor]` | Shows your personal best |
| `/ta runs [floor]` | Shows your last runs |
| `/ta profit` | Shows your Catacombs profit |
| `/ta share` | Asks again if you want to share your look |
| `/ta requeue` | Starts the same floor again |
| `/ta requeue <seconds>` | Sets how long the auto requeue waits |
| `/ta p3` | Shows the P3 stats of the run |

You can also set a key for the menu and the HUD editor in **Settings > Keybinds**.

## Is it safe to use?

TripleAddons doesn't play for you: it has no macros, auto-clickers or auto-terminals. In the leap, terminal, Croesus and Party Finder menus, one click of yours is one click in the real menu, never more.

These are the things it sends to Hypixel without you typing them:

- **On at first**: party messages when the score reaches 270 and 300 and when the Mimic dies, and `/secretcount` when a run starts and ends, for the run recap.
- **Off until you use them**: the kick of the blacklist, greetings, chat commands, the Melody message, the leap message and the auto requeue.

You can turn off each one in `/ta`.

The auto requeue is off by default because it sends the command to start the next run without you pressing anything, and Hypixel doesn't allow automating gameplay. The requeue key does the same with your own key press.

Hypixel doesn't approve any mod, so **use it at your own risk**. [Their rules](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications) don't allow auto sprint, mini-maps or anything that gives an advantage. Auto sprint is off by default. The cheater version, with mobs through walls and the full map, is the one with the most risk.

## Privacy

The mod asks before it shares anything about how you look, and it never gets your password or your session. These options use our server and you can turn off each one:

| Option | What leaves your computer | At first |
|---|---|---|
| **Share my look** | The colors of your name, your cape and your size | Asks you |
| **Player info** and the **Party Finder** stats | The UUID of the player you look up, and yours | On |
| **Secrets of each player** in the run recap | The UUIDs of the players in the run | On |
| **See other players** | Nothing about you, it only downloads the list | Off |

[PRIVACY.md](PRIVACY.md) says what the server keeps, for how long and how to delete it.

## Building

You need JDK 25.

```
./gradlew build
```

The two jars are saved in `build/libs`.

## Credits

TripleAddons is not made from scratch: parts of its code and data are adapted from these mods. Thanks to their authors.

- [NoammAddons](https://github.com/Noamm9/NoammAddons) by Noamm9 and contributors (GPL-3.0): the party tracking, the dungeon map and its room data, the score, the starred mobs, boss timers and more
- [Odin](https://github.com/odtheking/Odin) by odtheking (BSD-3-Clause): the Water Board, Boulder, Creeper Beams and Teleport Maze solvers and answers, the terminal layouts, the dragons and more
- [Skyblocker](https://github.com/SkyblockerMod/Skyblocker) (LGPL-3.0): how Tic Tac Toe and Ice Path are read
- [SkyHanni](https://github.com/hannibal002/SkyHanni) (LGPL-2.1): the party message patterns of auto kick
- [IllegalMap](https://github.com/UnclaimedBloom6/IllegalMap) by UnclaimedBloom6 (MIT): ideas for the map
- [Hypixel SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki): the Quiz answers

Each file that comes from another mod says so at the top, and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) has the full list with links to the originals.

Shoutout to **Pr0tuberancia**, the main tester of the mod.

## License

TripleAddons is under the [GNU GPL v3](LICENSE): you can use, change and share the code, and if you publish a mod with it, that mod has to be open under the same license. The parts that come from other projects keep theirs, in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

TripleAddons is not affiliated with Hypixel or Mojang.
