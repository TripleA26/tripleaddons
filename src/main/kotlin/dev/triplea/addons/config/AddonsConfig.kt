package dev.triplea.addons.config

import com.google.gson.GsonBuilder
import dev.triplea.addons.feature.CapeFile
import dev.triplea.addons.feature.Webhook
import dev.triplea.addons.gui.TerminalLook
import net.fabricmc.loader.api.FabricLoader
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** Everything is stored in `.minecraft/config/tripleaddons.json` (older `tripleas_special.json` / `partyguard.json` are migrated on first start). */
object AddonsConfig {

    class Entry(
        var name: String = "",
        var reason: String = "",
        var addedAt: Long = 0L,
    )

    /** Position of a HUD element: fraction of the screen (left, top) and size. */
    /**
     * Where a HUD element is. Saved in GUI pixels from the closest edge or the middle of the screen (like the vanilla
     * HUD, which is fixed in pixels around the hotbar), so it stays in the same spot next to the vanilla HUD when the
     * window size or the GUI scale changes. [x]/[y] (fraction of the screen) are only used by old configs.
     */
    class HudPos(
        var x: Float = 0f,
        var y: Float = 0f,
        var scale: Float = 1f,
        /** 0 = from the left/top edge, 1 = from the middle, 2 = from the right/bottom edge; -1 = old config. */
        var ax: Int = -1,
        var ay: Int = -1,
        /** GUI pixels from that anchor. */
        var ox: Float = 0f,
        var oy: Float = 0f,
    ) {
        fun px(screenW: Int): Float = if (ax < 0) x * screenW else anchor(ax, screenW) + ox
        fun py(screenH: Int): Float = if (ay < 0) y * screenH else anchor(ay, screenH) + oy

        /** Saves the reference point at ([px], [py]) on a [screenW]x[screenH] GUI. */
        fun place(px: Float, py: Float, screenW: Int, screenH: Int) {
            x = px / screenW
            y = py / screenH
            ax = third(px, screenW); ox = px - anchor(ax, screenW)
            ay = third(py, screenH); oy = py - anchor(ay, screenH)
        }

        private fun anchor(a: Int, size: Int): Float = when (a) { 0 -> 0f; 1 -> size / 2f; else -> size.toFloat() }
        private fun third(v: Float, size: Int): Int = when { v < size / 3f -> 0; v > size * 2f / 3f -> 2; else -> 1 }
    }

    const val SEND = "*"

    /** How a cape file is read. */
    class CapeOptions(
        /** 0 = works it out, 1 = cape layout, 2 = any picture. */
        var readAs: Int = 0,
        /** Which part of a picture is used, 0-100. */
        var position: Int = 50,
        /** Animation speed, percent. */
        var speed: Int = 100,
        /** The part of a picture that you chose in the editor, instead of [position]. */
        var cut: CapeFile.Cut? = null,
        /** Name of the picture you sent for approval, empty = none, [SEND] = has to be sent as it is now. */
        var sent: String? = "",
        /** How the file was when you sent it. */
        var sentAs: String? = "",
        /** The names of the pictures you sent of this file before. If one is yours, a new one is the same cape, adjusted. */
        var sentBefore: MutableList<String>? = null,
    )

    class Data {
        /** Master switch for the auto-kick. */
        var enabled: Boolean = true

        /** true = only reacts to "Party Finder > X joined the group!", false = any "X joined the party." */
        var onlyPartyFinder: Boolean = true

        /** Sends a message to party chat before kicking. */
        var announceInParty: Boolean = false

        /** Message sent to party chat before the kick. Placeholders: {name} and {reason}. */
        var kickMessage: String = "{name} is blacklisted, removing them from the party."

        /** Ticks (20 = 1s) between each command sent, to avoid spamming the server. */
        var kickDelayTicks: Int = 6

        /** Greets people who join through the Party Finder (party chat). */
        var greeterEnabled: Boolean = false

        /** Greeting sent to party chat. Placeholders: {name}, {class} and {level}. */
        var greeterMessage: String = "Hi {name}!"

        /** Ticks (20 = 1s) to wait before sending the greeting. */
        var greeterDelayTicks: Int = 20

        /** Sends a message to party chat when a dungeon run ends. */
        var farewellEnabled: Boolean = false

        /** Message sent to party chat when the run ends. */
        var farewellMessage: String = "GG, thanks for the run!"

        /** Ticks (20 = 1s) to wait after the run ends before sending the farewell. */
        var farewellDelayTicks: Int = 40

        /** The dungeon data of who joins your party. */
        var playerInfo: Boolean = true
        var playerInfoFinder: Boolean = false
        var playerInfoGear: Boolean = true
        var playerInfoButtons: Boolean = true
        /** "M7", or empty for the last floor you played. */
        var playerInfoFloor: String = ""

        /** The Party Finder of dungeons as a list. */
        var finderList: Boolean = true
        /** The class you play, as it was seen last. */
        var finderSeenClass: String = ""
        /** The dungeon data of the players of the party under the mouse. */
        var finderStats: Boolean = true

        /** Commands written in the chat ("!warp", "!f7", "!ping"), and the chats where they work. */
        var chatCommands: Boolean = false
        var chatCommandsParty: Boolean = true
        var chatCommandsPrivate: Boolean = true
        var chatCommandsGuild: Boolean = false
        var chatCommandsCoop: Boolean = false
        /** Who can use each command: 0 = off, 1 = only you, 2 = everyone. The ones not here use their default. */
        var chatCommandWho: MutableMap<String, Int> = mutableMapOf()
        /** Ticks to wait before answering. */
        var chatCommandDelay: Int = 6
        /** "o/" and ":cat:" go out as faces in what you write. */
        var chatFaces: Boolean = true
        /** Shortcuts of the faces you turned off. */
        var chatFacesOff: MutableSet<String> = mutableSetOf()
        /** Your own: shortcut in lower case to its text. */
        var chatFacesOwn: MutableMap<String, String> = linkedMapOf()
        /** "!inv" in a private message: 0 = nothing, 1 = asks you, 2 = invites at once. */
        var chatInviteRequests: Int = 1
        /** "!dt" in the party: reminder when the run ends, and optionally a party message. */
        var chatDowntime: Boolean = true
        var chatDowntimeTell: Boolean = false

        /** Starts the same floor again when a run ends (party leader). */
        var autoRequeue: Boolean = false
        /** Seconds. */
        var requeueDelay: Int = 5
        /** Not if someone left the party since the run started. */
        var requeueFullParty: Boolean = true
        /** The countdown stops while a chest or another menu is open. */
        var requeueWaitMenus: Boolean = true

        /** F7 phase 2: replaces the diorite pillars with colored glass (client side). */
        var iHateDiorite: Boolean = true

        /** Draws a line to nearby dungeon bats. */
        var batTracer: Boolean = true

        /** true = only bats with a clear line of sight (nothing in between); false = also bats behind walls. */
        var batTracerNeedsLineOfSight: Boolean = false

        /** Line from your crosshair to each bat. */
        var batTracerLine: Boolean = true

        /** Glow outline that follows the shape of each bat. */
        var batHighlight: Boolean = true

        /** Color of the bat line and highlight, 0xRRGGBB. */
        var batColor: Int = 0x55FF55

        /** Starred mobs highlight (dungeon clear, not in the boss). */
        var starMobs: Boolean = true

        /** 0 = outline (glow), 1 = box, 2 = outline + box. */
        var starMobsStyle: Int = 0

        /** false = only the starred mobs you can see (nothing in between). */
        var starMobsThroughWalls: Boolean = true
        /** Shadow Assassins, and Fels that are still asleep. */
        var starMobsInvisible: Boolean = true
        /** Cheater version, like [starMobsThroughWalls], [batTracerNeedsLineOfSight] and [dungeonMapScan]: the legit one ignores them. */
        var bossThroughWalls: Boolean = true
        var terminalStopWrong: Boolean = true

        /** Max distance in blocks. */
        var starMobsRange: Int = 40

        /** Line from your crosshair: 0 = off, 1 = to the nearest, 2 = to all. */
        var starMobsTracer: Int = 0

        /** Mini-bosses (Shadow Assassin, Lost Adventurer, ...) in their own color. */
        var starMobsMini: Boolean = true

        /** Fels (starred endermen) in their own color. */
        var starMobsFel: Boolean = true

        var starMobsColor: Int = 0xFFC83D
        var starMobsMiniColor: Int = 0xFF4F3A
        var starMobsFelColor: Int = 0xFF6FD8

        /** Short white flash when a new starred mob is found. */
        var starMobsFlash: Boolean = true

        /** Color slowly breathes. */
        var starMobsPulse: Boolean = false

        /** Box and line opacity, %. */
        var starMobsBoxOpacity: Int = 90

        /** Box and line width. */
        var starMobsLineWidth: Int = 2

        /** Small HUD: starred left near you and the nearest mini-boss. */
        var starMobsHud: Boolean = true

        /** Accent color of the GUI, 0xRRGGBB. */
        var uiColor: Int = 0x3FB8AF

        /** Max distance (blocks) for the bat tracer. */
        var batTracerRange: Int = 30

        /** Posts to a Discord webhook when somebody is added to / removed from the blacklist. */
        var webhookEnabled: Boolean = false

        /** Discord webhook URL (secret: never printed or logged). Saved in its own file, see [SecretFile]. */
        @Transient
        var webhookUrl: String = ""

        /** F7 phase 3: counts terminals / devices / levers per player and prints a summary (only you see it). */
        var p3Stats: Boolean = true

        /** Popup on screen + a line in your chat (not the party) when the I4 device is completed. */
        var i4Alert: Boolean = true

        /**
         * I4 popup texts. `{name}` = who finished the device, `&a`, `&l`... = color / style codes.
         * Leave one empty to hide that line.
         */
        var i4AlertTitle: String = "&a&lI4 DONE!"
        var i4AlertSubtitle: String = "&7{name} completed the device"

        /** I4 popup position (fraction of the screen: x = center, y = top) and size. Edit with /ta hud. */
        var i4AlertX: Float = 0.5f
        var i4AlertY: Float = 0.444f
        var i4AlertScale: Float = 1f

        /** Visual cleanup: hides the fire overlay on your screen. */
        var hideFireOverlay: Boolean = true

        /** Changing the camera skips the view from the front. */
        var noFrontCamera: Boolean = false

        /** Everything lit, also in the dark. */
        var fullbright: Boolean = false
        var fullbrightLevel: Int = 100
        var fullbrightDungeons: Boolean = false

        /** Sprints without holding the key. */
        var autoSprint: Boolean = false
        var autoSprintDungeons: Boolean = false
        /** Sprinting in water makes you swim. */
        var autoSprintNoWater: Boolean = false

        /** The block you are looking at, instead of the thin black outline of the game. */
        var blockOverlay: Boolean = true
        /** 0 = outline, 1 = filled, 2 = both. */
        var blockOverlayStyle: Int = 2
        var blockOverlayColor: Int = 0xFFFFFF
        var blockOverlayFillColor: Int = 0x8FB8FF
        var blockOverlayOpacity: Int = 20
        var blockOverlayWidth: Int = 3
        /** Slides to the next block instead of jumping. */
        var blockOverlaySlide: Boolean = true
        /** A whole block instead of its real shape. */
        var blockOverlayFullBlock: Boolean = false
        /** The outline shows over the blocks in front of it. */
        var blockOverlayThrough: Boolean = false
        var blockOverlayDungeons: Boolean = false

        /** The block an Etherwarp would take you to. */
        var etherwarp: Boolean = true
        /** Also without sneaking. */
        var etherwarpAlways: Boolean = false
        /** 0 = outline, 1 = filled, 2 = both. */
        var etherwarpStyle: Int = 2
        var etherwarpColor: Int = 0x4FE08A
        /** The block that stops it, when there is no room to stand on it. */
        var etherwarpFail: Boolean = true
        var etherwarpFailColor: Int = 0xFF5555
        /** A whole block instead of its real shape. */
        var etherwarpFullBlock: Boolean = false
        var etherwarpOpacity: Int = 30
        var etherwarpWidth: Int = 2
        /** The outline shows over the blocks in front of it. */
        var etherwarpThrough: Boolean = true
        /** Your own sound instead of the one of the server. */
        var etherwarpSound: Boolean = true
        var etherwarpSoundType: Int = 0
        /** %, over 100 it plays several times at once. */
        var etherwarpSoundVolume: Int = 100
        var etherwarpSoundPitch: Int = 120

        /** Gyrokinetic Wand: the area it pulls from and its cooldown. */
        var gyroArea: Boolean = true
        /** The ring goes up and down with the floor instead of being flat. */
        var gyroFollowFloor: Boolean = true
        /** Tenths of a block. 0 = no wall. */
        var gyroWall: Int = 8
        var gyroFill: Int = 12
        /** Outline of the block in the middle. */
        var gyroCenter: Boolean = true
        var gyroWidth: Int = 3
        var gyroThrough: Boolean = false
        var gyroCooldown: Boolean = true
        var gyroColor: Int = 0xB06CFF
        var gyroCooldownColor: Int = 0xFF5555

        /** Spring Boots: where the jump you are charging would take you. */
        var springBoots: Boolean = true
        var springMark: Boolean = true
        var springHud: Boolean = true
        /** The place you look at, and if the jump is enough for it. */
        var springLedge: Boolean = true
        var springColor: Int = 0x5AC8FA
        var springReachColor: Int = 0x4FE08A
        var springBlockedColor: Int = 0xFF5555
        var springOpacity: Int = 25
        var springWidth: Int = 2
        var springThrough: Boolean = true

        /** The Strength you get from your Ragnarock. */
        var ragnarock: Boolean = true
        var ragnarockHud: Boolean = true
        /** Also before using it, while it is in your hand. */
        var ragnarockHeld: Boolean = true
        var ragnarockChat: Boolean = true
        var ragnarockParty: Boolean = false

        /** Changes the sky (stars, moon, sky color) to [skyTime], only on your screen. */
        var skyEnabled: Boolean = false

        /** World time used for the sky, in ticks (0..23999). 18000 = midnight, 13000 = night, 6000 = noon. */
        var skyTime: Int = 18000

        /** Where the sky change applies: 0 = everywhere, 1 = any dungeon, 2 = only the F7/M7 boss room. */
        var skyScope: Int = 2

        /** Astral sky: replaces the whole sky with a procedural starry nebula, everywhere (only where the real sky is visible). */
        var astralEnabled: Boolean = false

        /** 0 = teal, 1 = blue, 2 = purple, 3 = aurora green, 4 = storm (cloudy night, the default), 5 = galaxy, 6 = nebula. */
        var astralPalette: Int = 4

        /** Nebula brightness, 0..100. */
        var astralNebula: Int = 55

        /** Amount of stars, 0..100. */
        var astralStars: Int = 60

        /** Stars flicker slightly. */
        var astralTwinkle: Boolean = true

        /**
         * Astral sky in the F7/M7 boss room (no other part of a dungeon has it): 0 = never, 1 = only phase 2 (Storm),
         * 2 = the whole boss.
         */
        var astralBoss: Int = 1

        /** Blocks added to the height of the indoor sky plane (Dungeon Hub / boss room), -40..40. */
        var astralPlaneOffset: Int = 0

        /** A ringed planet in the procedural astral sky. */
        var astralPlanet: Boolean = true

        /** Picture of your own for the astral sky (file name in config/tripleaddons/sky/), "" = procedural. */
        var astralImage: String = ""

        /** How the picture covers the sky: 0 = auto, 1 = 360° panorama, 2 = wallpaper over the upper half. */
        var astralImageFit: Int = 0

        /** Brightness of the picture, percent. */
        var astralImageBright: Int = 100

        /** Yaw rotation of the picture, degrees. */
        var astralImageRotate: Int = 0

        /** Draw the mod's twinkling stars over your picture too. */
        var astralImageStars: Boolean = false

        var blacklist: MutableList<Entry> = mutableListOf()

        /** Positions of the movable HUD elements, by id. Edit with /ta hud. */
        var hud: MutableMap<String, HudPos> = mutableMapOf()

        /** Dark box behind the HUD elements. */
        var hudBackground: Boolean = true

        /** HUD elements on the right are pushed left when the scoreboard grows over them. */
        var hudAvoidSidebar: Boolean = true

        /** Saves every dungeon run in config/tripleaddons/runs/ (splits, score, deaths, team). */
        var runHistory: Boolean = true

        /** What each one did, when the run ends: rooms, secrets, deaths. */
        var runRecap: Boolean = true
        /** Opens the recap with the map instead of only writing it in the chat. */
        var runRecapOpen: Boolean = false
        /** Secrets of each player: your count from /secretcount, the others from the API of Hypixel. */
        var runRecapSecrets: Boolean = true

        /** Runs kept per floor; the oldest are removed. */
        var runHistoryMax: Int = 1000

        /** Run cleanup: newest runs kept per floor (PBs and best splits are always kept). */
        var runCleanKeep: Int = 20
        /** Deletes runs older than this many days when the game starts (0 = never). */
        var runAutoCleanDays: Int = 0
        /** Chat line with your runs together when someone joins the party. */
        var teammateHistory: Boolean = true
        /** Sound each time you get a secret, and optionally when the counter of the room goes up for someone else. */
        var secretChime: Boolean = false
        var secretChimeTeam: Boolean = false
        var secretChimeSound: Int = 0
        /** %, over 100 it plays several times at once. */
        var secretChimeVolume: Int = 70
        /** Alert when a room is cleared: all its starred mobs are dead. */
        var roomClear: Boolean = true
        /** Also the rooms your teammates clear. */
        var roomClearAll: Boolean = false
        var roomClearText: String = "&a&lRoom cleared"
        /** Secrets left in the room, under the text. */
        var roomClearSecrets: Boolean = true
        var roomClearSeconds: Int = 2
        /** 0 = none, then the same ones as the secret sound. */
        var roomClearSound: Int = 2
        var roomClearVolume: Int = 100
        /** Blood spawned / cleared times in chat. */
        var bloodTimer: Boolean = true

        /** Our Spirit Leap menu, with the class of each corner (top left, top right, bottom left, bottom right) and the one that fills yours. */
        var leapMenu: Boolean = true
        var leapKeys: Boolean = true
        var leapSize: Int = 100
        var leapCorners: MutableList<String> = mutableListOf("Archer", "Berserk", "Healer", "Tank", "Mage")
        var leapMessage: Boolean = false
        var leapMessageText: String = "Leaped to {name}"

        /** Our menu for the terminals of floor 7: the look in use (ready-made or yours, by name) and yours. */
        var terminalMenu: Boolean = true
        var terminalLook: String = "Triple"
        var terminalOwn: MutableList<TerminalLook> = mutableListOf()
        var terminalSize: Int = 100
        /** Numbers lit up in Click in order, with the one to click. */
        var terminalAhead: Int = 3
        var terminalTitle: Boolean = true
        var terminalTime: Boolean = true
        var terminalProgress: Boolean = true
        var terminalPath: Boolean = false
        /** The slots with nothing to do. */
        var terminalSlots: Boolean = true
        /** The time on the screen when you finish one. */
        var terminalResult: Boolean = true
        /** Best time of each terminal, in ms, in a run and practicing. */
        var terminalBest: MutableMap<String, Int> = mutableMapOf()
        var practiceBest: MutableMap<String, Int> = mutableMapOf()
        var practicePing: Int = 0
        /** The terminal to practice, empty = a random one each time. */
        var practiceType: String = ""

        /** Tells the party how your Melody goes. */
        var melodyMessage: Boolean = false
        var melodyText: String = "Melody {percent}"
        /** When: opening it, one row done, two, finished. */
        var melodyWhen: MutableList<Boolean> = mutableListOf(false, true, true, true)
        /** The message when it's finished came off before 0.44.1, so it's turned on once for those who never chose. */
        var melodyFinishOn: Boolean = false

        /** Blood helper: when to kill each mob of the Watcher. */
        var bloodHelper: Boolean = true
        var bloodLane: Boolean = true
        var bloodMarkers: Boolean = true
        /** After the first four: the time over each flying head. */
        var bloodHeadTimer: Boolean = true
        var bloodPopup: Boolean = true
        var bloodText: String = "&a&lKill"
        /** 0 = off, 1 = first four, 2 = every mob. */
        var bloodSound: Int = 2
        var bloodWaitColor: Int = 0xF0A63A
        var bloodKillColor: Int = 0x55E06A
        /** Moves the moment of the first four mobs, in ms. */
        var bloodOffsetMs: Int = 0
        /** Learned from your runs: ticks a head flies before it is a mob. */
        var bloodTicksSlow: Float = 80f
        var bloodTicksFast: Float = 42f

        /** Puzzle rooms. Each solver has its own switch. */
        var puzzles: Boolean = true
        var puzzleBlaze: Boolean = true
        var puzzleBeams: Boolean = true
        var puzzleWeirdos: Boolean = true
        var puzzleQuiz: Boolean = true
        var puzzleTicTacToe: Boolean = true
        var puzzleWater: Boolean = true
        var puzzleBoulder: Boolean = true
        var puzzleIceFill: Boolean = true
        var puzzleIcePath: Boolean = true
        var puzzleMaze: Boolean = true
        /** Colors of what to do now, what comes after, the rest and what not to touch. */
        var puzzleNowColor: Int = 0x4FE08A
        var puzzleNextColor: Int = 0xFFC24B
        var puzzleRestColor: Int = 0xD070F0
        var puzzleWrongColor: Int = 0xFF5555
        var puzzleOpacity: Int = 35
        var puzzleWidth: Int = 3
        /** Outlines and lines show over the blocks in front of them. */
        var puzzleThrough: Boolean = true
        /** A line from your crosshair to what to do now. The Water Board has its own switch. */
        var puzzleLines: Boolean = false
        var puzzleWaterLine: Boolean = true
        var puzzleTextSize: Int = 100
        /** How many blazes are marked. */
        var puzzleBlazeCount: Int = 3
        /** The blaze you aim at turns red when it isn't the next one. */
        var puzzleBlazeAim: Boolean = true
        /** The answer that ends first instead of the one with fewer pulls. */
        var puzzleWaterFast: Boolean = false
        /** Sound when it is time to pull a lever. */
        var puzzleWaterSound: Boolean = true
        /** A shorter answer than the known one, if all its buttons are there. */
        var puzzleBoulderFast: Boolean = true
        /** Only the next push instead of all of them. */
        var puzzleBoulderNext: Boolean = false
        /** How long each puzzle took, in your chat. */
        var puzzleTimes: Boolean = true
        /** Best time of each puzzle, in ms. */
        var puzzleBest: MutableMap<String, Long> = LinkedHashMap()
        /** Answers of the quiz that the list of the mod didn't have or had wrong, saved when you got them right. */
        var quizLearned: MutableMap<String, dev.triplea.addons.dungeon.puzzle.Quiz.Learned> = LinkedHashMap()
        /** Something to click when a puzzle fails, to get an Architect's First Draft from your sacks. */
        var puzzleDraft: Boolean = true

        /** F5 / M5: the real Livid. */
        var lividSolver: Boolean = true
        var lividOutline: Boolean = true
        var lividLine: Boolean = true
        /** The other Livids and their names aren't drawn. */
        var lividHideWrong: Boolean = false
        /** His health over his head, in %. */
        var lividHealth: Boolean = true
        var lividHealthSize: Int = 100
        /** Time until he can be hurt. */
        var lividTimer: Boolean = true

        /** F4 / M4: Spirit Bear and Spirit Bow. */
        var thornHelper: Boolean = true
        var thornHud: Boolean = true
        var thornOutline: Boolean = true
        var thornBears: Boolean = true
        var thornBow: Boolean = true
        var thornBowLine: Boolean = true
        var thornBowAlert: Boolean = true
        var thornBowText: String = "&b&lSpirit Bow"
        /** One bow hit left: the next bear is the last. */
        var thornLastBear: Boolean = true
        var thornSound: Boolean = true
        var thornColor: Int = 0xFF5555
        var thornBearColor: Int = 0xFF55FF
        var thornBowColor: Int = 0x55FFFF
        /** Learned from your runs: server ticks from the full ring to the bear. */
        var thornBearTicks: Float = 68f

        /** F6 / M6: time until each terracotta revives. */
        var terracottaTimer: Boolean = true
        var terracottaSize: Int = 100
        var terracottaColor: Int = 0xFFFFFF
        /** The last three seconds. */
        var terracottaSoonColor: Int = 0xFF5555
        /** Learned from your runs, in server ticks. 0 = nothing learned yet. */
        var terracottaTicks: Float = 0f
        var terracottaTicksMaster: Float = 0f

        /** F7 / M7: the timers of each boss, in server ticks. */
        var bossTimers: Boolean = true
        var timerPad: Boolean = true
        var timerPillar: Boolean = true
        var timerLightning: Boolean = true
        var timerTerminals: Boolean = true
        var timerGoldor: Boolean = true
        var timerNecron: Boolean = true
        /** Server ticks from Storm's call to the moment of the purple pillar. */
        var timerPillarTicks: Int = 55
        var timerPillarSound: Boolean = true
        var timerInTicks: Boolean = false
        var timerNames: Boolean = true
        var timerBars: Boolean = true
        var timerColor: Int = 0xFFFFFF
        /** The last third of each timer. */
        var timerSoonColor: Int = 0xFF5555

        /** F7 / M7 terminals: the gate of the section, marked while nobody has destroyed it. */
        var gateMarker: Boolean = true
        var gateColor: Int = 0xFF5555
        /** Fill of the gate, in percent. */
        var gateOpacity: Int = 25
        /** Blocks of each gate (x1, y1, z1, x2, y2, z2), learned when one is destroyed in front of you. */
        var gateBoxes: MutableMap<String, List<Int>> = mutableMapOf()

        /** F7 / M7 terminals, Simon Says: the buttons in order. */
        var simonSays: Boolean = true
        var simonColor: Int = 0x55FF55
        /** Fill of the first button, in percent. */
        var simonOpacity: Int = 70
        var simonNumbers: Boolean = true
        var simonNumberSize: Int = 60
        /** Three lanterns at the start are a skipped stage. */
        var simonSkip: Boolean = true
        var simonBroke: Boolean = true

        /** F7 / M7 terminals, I4: the block to shoot and where to aim. */
        var i4Helper: Boolean = true
        var i4Aim: Boolean = true
        var i4Next: Boolean = true
        var i4Hit: Boolean = true
        var i4Count: Boolean = true
        var i4Color: Int = 0x55FF55
        var i4HitColor: Int = 0xFF5555
        var i4Opacity: Int = 50

        /** M7: the relics of the Wither King. */
        var kingRelic: Boolean = true
        /** A line in your chat when they appear. */
        var relicSpawnChat: Boolean = true
        var relicPlaces: Boolean = true
        var relicCauldron: Boolean = true
        var relicLine: Boolean = true
        var relicSound: Boolean = true
        var relicChat: Boolean = true
        var relicTeam: Boolean = false
        /** Fastest time from picking up each relic to placing it, in server ticks. */
        var relicBest: MutableMap<String, Int> = mutableMapOf()

        /** Server lag: shown after this many ms without a tick, or always with the TPS; and the time it took from the run. */
        var lagHud: Boolean = true
        var lagAlways: Boolean = false
        var lagAfterMs: Int = 500
        var lagSummary: Boolean = true

        /** Small HUD with the floor, run time and the current part of the run. */
        var runTimerHud: Boolean = true

        /** Live splits HUD with the difference to your PB. */
        var splitsHud: Boolean = true

        /** What the splits compare against: 0 = your PB run, 1 = your best segments (sum of best). */
        var splitsCompare: Int = 0

        /** A line in your chat on every split with the difference (only you see it). */
        var splitsChat: Boolean = false

        /** Summary in your chat when a run ends: time vs PB, new PB, gold splits. */
        var splitsSummary: Boolean = true

        /** Last line of the splits HUD: your sum of best segments. */
        var splitsShowSumOfBest: Boolean = true

        /** /ta menu: panel opacity (20-100 %). */
        var guiOpacity: Int = 95

        /** /ta menu: how much of the accent color goes into backgrounds and lines (0-40 %). */
        var guiTint: Int = 6

        /** /ta menu: how dark the game behind it gets (0-100 %). */
        var guiDim: Int = 55

        /** /ta menu: animations (opening, tabs, switches, hover). */
        var guiAnimations: Boolean = true

        /** /ta menu: animation speed, percent. */
        var guiAnimSpeed: Int = 100

        /** /ta menu: panel on the right with the name and description of the option under the mouse. */
        var guiDetailPanel: Boolean = true

        /** /ta menu: 0 = underline under the selected tab, 1 = filled block. */
        var guiTabStyle: Int = 0

        /** Version of the menu style the config was last migrated to. */
        var guiStyleVersion: Int = 0

        /** /ta menu position: offset from the center of the screen, in menu pixels (drag the top bar). */
        var guiOffX: Int = 0
        var guiOffY: Int = 0

        /** /ta menu size: 0 = same as the game GUI scale, 1-4 = that scale. */
        var guiSize: Int = 0

        /** Dark box behind the HUD elements: opacity (0-100 %). */
        var hudBgOpacity: Int = 40

        /** /ta menu: shadow under the text. */
        var guiTextShadow: Boolean = false

        /** /ta menu opens on the category you used last. */
        var guiLastCategory: String = "PARTY"

        /** Which feature you left open in each category of the menu. */
        var guiFeatures: MutableMap<String, String> = mutableMapOf()

        /** M7 dragons: HUD with how long the Ice Spray debuff (freeze, +10% damage) lasts on each dragon. */
        var iceSprayTimer: Boolean = true

        /** One line in your chat when a dragon is sprayed, with how long after spawning. */
        var iceSprayChat: Boolean = false

        /** M7 dragons: countdown until each dragon spawns, to time your Ice Spray. */
        var dragonSpawnTimer: Boolean = true

        /** Sound when it is time to spray. */
        var dragonSpawnSound: Boolean = true

        /**
         * Show the spray message this many ms before the spawn: the spray needs time to reach the server (your ping) and to cast.
         * 250 ms by default.
         */
        var sprayLeadTimeMs: Int = 250

        /** Text shown next to the dragon when it is time to spray (& codes, set with the swatches in the GUI). */
        var sprayText: String = "&bSpray"

        /** Dragon spawn timer: show only your dragon(s) of each pair, by class (always split). */
        var dragonSplit: Boolean = true

        /** Good dungeon chest drops (notable items or profit over [dropMinProfitM]) go to the Discord webhook. */
        var dropWebhook: Boolean = true

        /** ...and a line in your own chat. */
        var dropChat: Boolean = true

        /** Chest profit (millions) that counts as a good drop. */
        var dropMinProfitM: Int = 40
        /** Also report Handle, scrolls, master stars, dyes... even under the profit limit. Off = only profit counts. */
        var dropRareAlways: Boolean = false

        /** Catacombs profit tracker: saves your chests, drops, feathers, keys and time. */
        var profitTracker: Boolean = true
        var profitHud: Boolean = true

        /** What the profit HUD adds up, see ProfitPeriod: 0 session, 1 today, 2 last 7 days, 3 total. */
        var profitPeriod: Int = 0

        /** Profit HUD: graph of your profit chest by chest, and the line with what you spent. */
        var profitHudGraph: Boolean = true
        var profitHudCosts: Boolean = true

        /** Drops shown in the profit HUD, best first. 0 = none. */
        var profitHudDrops: Int = 5

        /** Keep the profit HUD on screen during the run too. */
        var profitHudInRun: Boolean = false

        /** Count the essence, the Kismet Feathers and the chest keys. */
        var profitEssence: Boolean = true
        var profitKismets: Boolean = true
        var profitKeys: Boolean = true

        /** Profit per hour: false = also the time between runs, true = only the time inside them. */
        var profitOnlyRunTime: Boolean = false

        /** Own menu for Croesus and for the reward chests, instead of the vanilla one. */
        var croesusMenu: Boolean = true
        var chestMenu: Boolean = true

        /** With the vanilla menus: profit next to them. */
        var chestPanel: Boolean = true

        /** Bazaar value of your drops: false = instant sell, true = sell offer. */
        var bazaarSellOffer: Boolean = false

        /** Dungeon score calculator: HUD with the live score (300 = S+). */
        var scoreHud: Boolean = true

        /** Score HUD: one line per part (skill, explore, speed, bonus) under the total. */
        var scoreHudDetail: Boolean = false

        /** Big "300" on screen and a sound the moment the score reaches 300. */
        var scoreAlert: Boolean = true

        /** The same for 270 (S). */
        var score270Alert: Boolean = false

        /** Colours the blood room portal to the boss once the score is 300. */
        var scorePortal: Boolean = true

        /** ...and in red before 300, so you can see it is not time yet. */
        var scorePortalBefore: Boolean = true

        /** Colour of the portal at 300 (RGB). */
        var scorePortalColor: Int = 0x3FE08A

        /** Count the +10 of Paul's EZPZ even if the election API can't be read. */
        var scoreForcePaul: Boolean = false

        /** The first death only costs 1 (Spirit pet). Off = 2. */
        var scoreSpiritFirstDeath: Boolean = true

        /** Score popups: your text and colour (& codes set with the swatches), how long they stay, with the run time under. */
        var score300Popup: String = "&a&l300 SCORE"
        var score270Popup: String = "&e&l270 SCORE"
        var scorePopupSeconds: Int = 3
        var scorePopupTime: Boolean = true

        /** Score milestones: a line in your chat and/or a party message at 270 and 300 ({time} = run time). */
        var score270Chat: Boolean = true
        var score300Chat: Boolean = true
        var score270Party: Boolean = true
        var score300Party: Boolean = true
        var score270Message: String = "270 score ({time})"
        var score300Message: String = "300 score ({time})"

        /** Dungeon map HUD. */
        var dungeonMap: Boolean = true
        /** Full map: the whole layout from the blocks already loaded (unopened rooms too). Off = only what Hypixel's map shows. */
        var dungeonMapScan: Boolean = false
        /** Room text: 0 checkmarks only, 1 secrets (+ puzzle names), 2 names, 3 names + secrets. */
        var dungeonMapText: Int = 1
        var dungeonMapCheckmarks: Boolean = true
        var dungeonMapHeads: Boolean = true
        var dungeonMapInfo: Boolean = true
        var dungeonMapBorder: Boolean = false
        /** Background of the map, %. */
        var dungeonMapBg: Int = 55

        /** Map style: 0 = TripleAddons (bevelled tiles, corner badges, class rings), 1 = classic (flat, checkmarks). */
        var dungeonMapStyle: Int = 0
        /** Size of the player heads on the map (map pixels). */
        var dungeonMapHeadSize: Int = 7
        /** Ring around each head in the colour of the player's class. */
        var dungeonMapClassRing: Boolean = true
        /** Room colours by type (RGB), see DungeonMapHud.DEFAULT_COLORS. */
        var dungeonMapColors: MutableMap<String, Int> = mutableMapOf()

        /** Party message when you kill the Mimic (others' score calculators count it). */
        var mimicMessage: Boolean = true
        var mimicMessageText: String = "Mimic dead!"

        /** Blessings HUD (Power, Time, Life, Wisdom, Stone). */
        var blessingsHud: Boolean = true
        var blessingsCompact: Boolean = true

        /** M7 P5: ticks after the 100 until a dragon really shows up (learned automatically from each spawn). */
        var dragonSpawnExtraTicks: Float = 0f
        var dragonSpawnSamples: Int = 0
        /** 1 = the learned times come from the clock that doesn't count extra packets. */
        var clockVersion: Int = 0

        /** M7 P5: the spawn countdown floating over each dragon's statue (seen through walls). */
        var dragonWorldTimer: Boolean = true

        /** Size of the timer over the statues, %. */
        var dragonWorldTimerSize: Int = 170

        /** M7 P5, Healer/Tank: big spray message on the screen at the moment to spray (movable HUD "Spray alert"). */
        var sprayAlert: Boolean = true

        /** M7 P5: box of the area each dragon has to die in (where it "counts"), while it is spawning or alive. */
        var dragonBoxes: Boolean = true

        /** M7 P5: health over each dragon. */
        var dragonHealth: Boolean = true

        /** Size of that number, %. */
        var dragonHealthSize: Int = 280

        /** The color of the dragon in words before the number. */
        var dragonHealthName: Boolean = false

        /** Without the name the server puts over the dragons. */
        var dragonHideName: Boolean = true

        /** M7 P5: line from your crosshair to each dragon (to its statue while it spawns), in its color. */
        var dragonTracer: Boolean = false

        /** M7 P5: outline around each dragon in its own color (no tracer line). */
        var dragonEsp: Boolean = true

        /** Use your current ping (tablist) as the lead instead of [sprayLeadTimeMs]. */
        var sprayLeadUsePing: Boolean = false

        /** Cooldown HUD for Bonzo's Mask, Spirit Mask and the Phoenix pet. */
        var maskTimers: Boolean = true

        /** Mask timers only inside dungeons. */
        var maskTimersDungeonOnly: Boolean = false

        /** Keep the slots of the items you own on screen when they are ready. */
        var maskTimersAlways: Boolean = false

        /** Slots one under the other instead of in a row. */
        var maskTimersVertical: Boolean = false

        /** Names next to / under the slots. */
        var maskTimersNames: Boolean = false

        /** Centered timer while a mask or the Phoenix keeps you invincible. */
        var maskInvulnHud: Boolean = true

        /** Sound when a cooldown ends. */
        var maskReadySound: Boolean = true

        /** With "show when ready": only keep them on screen in the boss (in the rest of the dungeon only while on cooldown). */
        var maskTimersAlwaysBossOnly: Boolean = false

        /** Sound when a mask or the Phoenix saves you. */
        var maskProcSound: Boolean = true

        /** Head skins of the masks and the Phoenix, learned from your inventory, so the icons are right after a restart. */
        var maskHeadTextures: MutableMap<String, String> = mutableMapOf()

        /** Phoenix pet: how long Rekindle makes you immune (ms), learned from your pet's level / lore. 0 = unknown (4 s). */
        var phoenixInvulnMs: Int = 0
        var phoenixLevel: Int = 0

        /** Your name with your own text and colors, only on your screen. Empty text = your real name with the colors. */
        var customName: Boolean = false
        var nameText: String = ""
        /** 0 = solid, 1 = fade, 2 = rainbow, 3 = color of your class. */
        var nameMode: Int = 1
        var nameColor: Int = 0x3FB8AF
        /** Colors of the fade, 2 to 5. */
        var nameStops: MutableList<Int> = mutableListOf(0x3D7BFF, 0x9CF0FF)
        /** The fade goes and comes back every 8 letters instead of taking the whole name. */
        var nameRepeat: Boolean = false
        /** 0 = still, 1 = slide, 2 = shine, 3 = breathe. */
        var nameMove: Int = 2
        var nameSpeed: Int = 100
        var nameBold: Boolean = false
        var nameItalic: Boolean = false
        var nameUnderline: Boolean = false
        var nameInChat: Boolean = true
        var nameInTab: Boolean = true
        var nameOverHead: Boolean = true
        var nameInPopups: Boolean = true
        /** The class you played last, for the class color outside dungeons. */
        var nameLastClass: String = "Tank"

        /** Your own cape, only on your screen. "mod:<name>" for the ones that come with the mod, or a file name. */
        var customCape: Boolean = false
        var cape: String = "mod:nebula"
        var capeElytra: Boolean = true
        /** Settings of each cape file. */
        var capeOptions: MutableMap<String, CapeOptions> = mutableMapOf()

        /** Your player bigger or smaller, only on your screen. Percent. */
        var ownSize: Boolean = false
        var ownSizeAll: Int = 100
        var ownSizeHeight: Int = 100
        var ownSizeWidth: Int = 100

        /** Sends the colors of your name, your cape and your size to our server, for the players who also have the mod. */
        var shareLook: Boolean = true
        /** They answered whether they want to share it. Until then nothing is sent. */
        var shareAnswered: Boolean = false
        val sharing: Boolean get() = shareLook && shareAnswered
        /** Who turned it off before there was a question has already answered. */
        val shareUnanswered: Boolean get() = shareLook && !shareAnswered
        /** Also the cape when it is a file of yours: the picture is sent, and others see it once it is approved. */
        var shareCapeFile: Boolean = false
        var capeSendVersion: Int = 0
        /** Shows the ones the other players share. */
        var seeLooks: Boolean = false
        var seeLookNames: Boolean = true
        var seeLookCapes: Boolean = true
        var seeLookSizes: Boolean = true
        /** The name of TripleA26, the maker of the mod, the way they write it. Also without seeing the looks of the others. */
        var seeMaker: Boolean = true
        /** "TripleAddons" in the chat with its own colors. */
        var brandInChat: Boolean = true
        /** For each of your accounts, what the server has now. */
        var lookOnServer: MutableMap<String, String> = mutableMapOf()
        /** For each of your accounts, the access you already know you have. */
        var knownAccess: MutableMap<String, dev.triplea.addons.feature.AccessNews.Known> = mutableMapOf()

        /** The mage beam in your own style instead of the particles. */
        var mageBeam: Boolean = false
        /** 0 = everyone's, 1 = only yours. */
        var beamWhose: Int = 0
        var beamHideParticles: Boolean = true
        /** 0 = straight, 1 = spiral, 2 = lightning, 3 = pulses. */
        var beamShape: Int = 0
        /** Like the custom name: 0 = solid, 1 = fade, 2 = rainbow, 3 = class. */
        var beamMode: Int = 1
        var beamColor: Int = 0x55C8F0
        var beamColor2: Int = 0xB06CFF
        var beamMove: Int = 1
        var beamSpeed: Int = 100
        /** Hundredths of a block. */
        var beamWidth: Int = 8
        var beamGlow: Int = 60
        var beamOpacity: Int = 90
        var beamTimeMs: Int = 600
        /** How it goes away: 0 = fades, 1 = gets thinner, 2 = from your hand to the end, 3 = at once. */
        var beamEnd: Int = 0
        var beamHit: Boolean = true

        /** Hotbar slots linked to inventory slots: shift click swaps them. */
        var slotLinks: Boolean = false
        /** For each set of links: inventory slot to hotbar slot (0-8). */
        var slotLinkSets: MutableMap<String, MutableMap<Int, Int>> = mutableMapOf()
        var slotLinkSet: Int = 1
        /** A set for each dungeon class instead of the numbered ones. */
        var slotLinkByClass: Boolean = false
        /** 0 = the slot under the mouse, 1 = all while holding shift, 2 = always all. */
        var slotLinkShow: Int = 0
        var slotLinkColor: Int = 0x3FB8AF
        /** A color for each hotbar slot. */
        var slotLinkColors: Boolean = true
        var slotLinkWidth: Int = 2
        var slotLinkFrames: Boolean = true
        var slotLinkSound: Boolean = true
    }

    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val file: Path get() = FabricLoader.getInstance().configDir.resolve("tripleaddons.json")
    /** Names the config had in older versions, newest first. */
    private val legacyFiles: List<Path>
        get() = listOf("tripleas_special.json", "partyguard.json").map { FabricLoader.getInstance().configDir.resolve(it) }

    var data = Data()
        private set

    val NAME_REGEX = Regex("^[A-Za-z0-9_]{1,16}$")

    /** Copy of the last config that could be read. */
    private val backup: Path get() = file.resolveSibling("tripleaddons.json.bak")

    private val webhook get() = SecretFile(file.resolveSibling("tripleaddons").resolve("webhook.txt"))

    private fun read(from: Path): Data? = Files.newBufferedReader(from).use { gson.fromJson(it, Data::class.java) }

    fun load() {
        try {
            // Config of the old versions: copy it once so nothing is lost
            if (!Files.exists(file)) {
                legacyFiles.firstOrNull { Files.exists(it) }?.let { Files.copy(it, file) }
            }
            if (Files.exists(file)) {
                webhook.takeFrom(file, "webhookUrl")
                data = read(file) ?: throw IllegalStateException("empty file")
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING)
            } else {
                save()
            }
        } catch (e: Exception) {
            // Left half written when the game or the PC went down
            System.err.println("[TripleAddons] Could not read the config, using the last copy: $e")
            webhook.takeFrom(backup, "webhookUrl")
            data = try { read(backup) } catch (_: Exception) { null } ?: Data()
        }
        data.webhookUrl = webhook.read()
        if (data.blacklist == null) data.blacklist = mutableListOf()
        if (data.hud == null) data.hud = mutableMapOf()
        if (data.chatFacesOff == null) data.chatFacesOff = mutableSetOf()
        if (data.chatFacesOwn == null) data.chatFacesOwn = linkedMapOf()
        if (data.leapCorners == null || data.leapCorners.sorted() != Data().leapCorners.sorted()) data.leapCorners = Data().leapCorners
        if (data.terminalOwn == null) data.terminalOwn = mutableListOf()
        for (look in data.terminalOwn) if (look.stops == null || look.stops.size !in 2..5) look.stops = TerminalLook().stops
        if (data.terminalBest == null) data.terminalBest = mutableMapOf()
        if (data.practiceBest == null) data.practiceBest = mutableMapOf()
        if (data.melodyWhen == null || data.melodyWhen.size != 4) data.melodyWhen = Data().melodyWhen
        if (!data.melodyFinishOn) {
            data.melodyFinishOn = true
            if (data.melodyWhen == listOf(false, true, true, false)) data.melodyWhen[3] = true
        }
        if (data.guiFeatures == null) data.guiFeatures = mutableMapOf()
        if (data.nameStops == null || data.nameStops.size !in 2..5) data.nameStops = Data().nameStops
        if (data.capeOptions == null) data.capeOptions = mutableMapOf()
        if (data.capeSendVersion < 1) {
            // The one that was shared before there was a button to send it
            if (data.shareCapeFile && !data.cape.startsWith("mod:")) data.capeOptions.getOrPut(data.cape) { CapeOptions() }.sent = SEND
            data.capeSendVersion = 1
            save()
        }
        if (data.lookOnServer == null) data.lookOnServer = mutableMapOf()
        if (data.knownAccess == null) data.knownAccess = mutableMapOf()
        if (data.slotLinkSets == null) data.slotLinkSets = mutableMapOf()
        if (data.puzzleBest == null) data.puzzleBest = mutableMapOf()
        if (data.quizLearned == null) data.quizLearned = mutableMapOf()
        if (data.chatCommandWho == null) data.chatCommandWho = mutableMapOf()
        if (data.clockVersion < 1) {
            // Learned with a clock that ran fast
            data.dragonSpawnExtraTicks = 0f
            data.dragonSpawnSamples = 0
            data.bloodTicksSlow = Data().bloodTicksSlow
            data.bloodTicksFast = Data().bloodTicksFast
            data.clockVersion = 1
            save()
        }
        if (data.guiStyleVersion < 2) {
            if ((data.uiColor and 0xFFFFFF) == OLD_DEFAULT_UI_COLOR) data.uiColor = DEFAULT_UI_COLOR
            data.guiStyleVersion = 2
            save()
        }
    }

    fun save() {
        try {
            Files.createDirectories(file.parent)
            val tmp = file.resolveSibling("tripleaddons.json.tmp")
            Files.newBufferedWriter(tmp).use { gson.toJson(data, it) }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING)
            webhook.write(data.webhookUrl)
        } catch (e: Exception) {
            System.err.println("[TripleAddons] Could not save the config: $e")
        }
    }

    const val DEFAULT_BAT_COLOR = 0x55FF55
    const val DEFAULT_UI_COLOR = 0x3FB8AF

    /** The accent of the versions before the 1.12 menu (purple). Moved to the new default once, if never changed. */
    private const val OLD_DEFAULT_UI_COLOR = 0xC264FE

    /** Parses "RRGGBB" or "#RRGGBB"; null when it isn't a valid color. */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        if (t.length != 6) return null
        return t.toIntOrNull(16)
    }

    fun hex(color: Int): String = "%06X".format(color and 0xFFFFFF)

    // GUI colors derived from the accent
    val accent: Int get() = 0xFF000000.toInt() or (data.uiColor and 0xFFFFFF)
    val accentDark: Int get() = scale(data.uiColor, 0.6f)
    val accentLight: Int get() = blendWhite(data.uiColor, 0.3f)
    val accentSelection: Int get() = (0x66 shl 24) or (data.uiColor and 0xFFFFFF)

    private fun scale(c: Int, f: Float): Int {
        val r = (((c shr 16) and 0xFF) * f).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 0xFF) * f).toInt().coerceIn(0, 255)
        val b = ((c and 0xFF) * f).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    }

    private fun blendWhite(c: Int, f: Float): Int {
        fun ch(v: Int) = (v + (255 - v) * f).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (ch((c shr 16) and 0xFF) shl 16) or (ch((c shr 8) and 0xFF) shl 8) or ch(c and 0xFF)
    }

    const val MAX_MESSAGE_LENGTH = 100
    const val DEFAULT_MESSAGE = "{name} is blacklisted, removing them from the party."
    const val DEFAULT_GREETER = "Hi {name}!"
    const val DEFAULT_FAREWELL = "GG, thanks for the run!"

    private fun cleanMessage(text: String) = text.replace(Regex("[\\r\\n]+"), " ").take(MAX_MESSAGE_LENGTH)

    fun setKickMessage(text: String) {
        data.kickMessage = cleanMessage(text)
        save()
    }

    fun setGreeterMessage(text: String) {
        data.greeterMessage = cleanMessage(text)
        save()
    }

    fun setFarewellMessage(text: String) {
        data.farewellMessage = cleanMessage(text)
        save()
    }

    /** Replaces {name}, {class} and {level} in the greeter message (class/level come from the Party Finder line). */
    fun formatGreeting(name: String, playerClass: String, level: String): String =
        data.greeterMessage
            .replace("{name}", name, ignoreCase = true)
            .replace("{class}", playerClass, ignoreCase = true)
            .replace("{level}", level, ignoreCase = true)
            .replace(Regex("\\s{2,}"), " ")
            .trim()

    /** Replaces {name} (and {reason}) in the configured message. */
    fun formatKickMessage(name: String, reason: String): String =
        data.kickMessage
            .replace("{name}", name, ignoreCase = true)
            .replace("{reason}", reason.ifBlank { "blacklist" }, ignoreCase = true)
            .trim()

    fun isBlacklisted(name: String) = data.blacklist.any { it.name.equals(name, ignoreCase = true) }

    fun find(name: String) = data.blacklist.firstOrNull { it.name.equals(name, ignoreCase = true) }

    enum class AddResult { ADDED, INVALID_NAME, ALREADY_THERE }

    fun add(name: String, reason: String = ""): AddResult {
        if (!NAME_REGEX.matches(name)) return AddResult.INVALID_NAME
        if (isBlacklisted(name)) return AddResult.ALREADY_THERE
        data.blacklist.add(Entry(name, reason.trim(), System.currentTimeMillis()))
        save()
        Webhook.added(name, reason.trim())
        return AddResult.ADDED
    }

    /** Adds the players of somebody else's list. The ones you already have stay as they are. Returns the ones added. */
    fun addAll(entries: List<Entry>): List<Entry> {
        val have = data.blacklist.mapTo(HashSet()) { it.name.lowercase() }
        val now = System.currentTimeMillis()
        val added = entries.filter { NAME_REGEX.matches(it.name) && have.add(it.name.lowercase()) }.map { Entry(it.name, it.reason, now) }
        if (added.isEmpty()) return added
        data.blacklist.addAll(added)
        save()
        Webhook.imported(added.size)
        return added
    }

    /** Takes out what [addAll] put in, except what was changed since. Returns how many. */
    fun undoAddAll(added: List<Entry>): Int {
        val before = data.blacklist.size
        data.blacklist.removeIf { e -> added.any { it === e } }
        val removed = before - data.blacklist.size
        if (removed > 0) {
            save()
            Webhook.undone(removed)
        }
        return removed
    }

    fun remove(name: String): Boolean {
        // Keep the real spelling of the entry for the webhook message
        val realName = find(name)?.name ?: name
        val removed = data.blacklist.removeIf { it.name.equals(name, ignoreCase = true) }
        if (removed) {
            save()
            Webhook.removed(realName)
        }
        return removed
    }
}
