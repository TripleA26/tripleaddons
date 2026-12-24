package dev.triplea.addons.gui

import dev.triplea.addons.dungeon.MelodyMessage
import dev.triplea.addons.dungeon.TerminalType
import dev.triplea.addons.feature.MaskTimers
import dev.triplea.addons.Edition
import dev.triplea.addons.Extras
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.config.AddonsConfig.AddResult
import dev.triplea.addons.config.BlacklistText
import dev.triplea.addons.feature.AstralSky
import dev.triplea.addons.feature.CapeReviews
import dev.triplea.addons.feature.CustomCape
import dev.triplea.addons.feature.AutoRequeue
import dev.triplea.addons.feature.PlayerInfo
import dev.triplea.addons.feature.ChatCommands
import dev.triplea.addons.feature.ChatFaces
import dev.triplea.addons.feature.CustomName
import dev.triplea.addons.feature.SharedLooks
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.feature.DungeonMapHud
import dev.triplea.addons.feature.MageBeam
import dev.triplea.addons.feature.NameColors
import dev.triplea.addons.feature.OwnSize
import dev.triplea.addons.util.FileDialog
import dev.triplea.addons.feature.I4Alert
import dev.triplea.addons.feature.SkyImages
import dev.triplea.addons.feature.Webhook
import dev.triplea.addons.util.ColorUtil
import dev.triplea.addons.util.InputCompat
import dev.triplea.addons.util.StyledText
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import kotlin.math.max
import dev.triplea.addons.util.Keybinds
import net.minecraft.client.KeyMapping
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Main TripleAddons screen (/ta).
 *
 * Laid out like the settings screen of a competitive game: a row of tabs across the top (the selected one underlined,
 * the line slides between tabs), the features of the tab in a list on the left, the options of the one you chose as rows (label on the left, the control
 * on the right: OFF/ON switches, < value > cycles, sliders), and a detail panel on the right with the name and description
 * of the option under the mouse. A search box on top looks through every tab. Messages with colors (I4 popup, dragon spray) are colored with swatches,
 * no `&` codes needed. Everything is drawn with `fill` + `text`.
 */
class AddonsScreen : Screen(Component.literal("TripleAddons")) {

    /**
     * Colors of the whole screen. They are worked out from the accent color and the Interface settings every frame,
     * so changing the accent tints the backgrounds, lines, hovers and scrollbar too, not only a few labels.
     */
    internal object C {
        private val d get() = AddonsConfig.data
        private val rgb get() = d.uiColor and 0xFFFFFF
        private val tint get() = d.guiTint.coerceIn(0, 40) / 100f
        private val alphaByte get() = d.guiOpacity.coerceIn(10, 100) * 255 / 100
        private val alpha get() = alphaByte shl 24

        val ACCENT: Int get() = AddonsConfig.accent
        val BG: Int get() = alpha or mix(0x0E0F13, rgb, tint)
        val SIDE: Int get() = alpha or mix(0x121318, rgb, tint * 1.4f)
        // Boxes and lines fade with the panel, a bit less so they stay readable
        val BOX: Int get() = (max(alphaByte, 0x50) shl 24) or mix(0x17181D, rgb, tint)
        val LINE: Int get() = (max(alphaByte, 0x80) shl 24) or mix(0x25262D, rgb, 0.18f + tint)
        val HOVER: Int get() = (0x1C shl 24) or rgb
        val SELECTED: Int get() = (0x30 shl 24) or rgb
        val SCROLL: Int get() = (0xB0 shl 24) or rgb
        /** Fill of the OFF half of a switch, and text on the accent. */
        val OFF: Int get() = (max(alphaByte, 0x90) shl 24) or mix(0x2C2D34, rgb, tint)
        val ON_TEXT: Int get() = if (luma(rgb) > 150) 0xFF101114.toInt() else 0xFFFFFFFF.toInt()
        val HOVER_ROW: Int get() = (0x16 shl 24) or 0xFFFFFF
        /** Solid bars of the chest and profit menus, the second one tinted. */
        val FOLDER: Int get() = (max(alphaByte, 0x90) shl 24) or mix(0x25272E, rgb, 0.05f + tint)
        val FOLDER_OPEN: Int get() = (max(alphaByte, 0xB0) shl 24) or mix(0x22242B, rgb, 0.34f)
        private fun luma(c: Int) = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        const val TEXT = 0xFFDCDDE3.toInt()
        const val MUTED = 0xFF80838E.toInt()
        const val FAINT = 0xFF50535C.toInt()
        const val DANGER = 0xFFE0566B.toInt()
        const val OK = 0xFF63C77D.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()

        private fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(sh: Int) = (((a shr sh) and 0xFF) + ((((b shr sh) and 0xFF) - ((a shr sh) and 0xFF)) * t)).toInt().coerceIn(0, 255)
            return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
    }

    private enum class Cat(val label: String) {
        PARTY("Party"), CLEAR("Clear"), BOSSES("Bosses"), ITEMS("Items"),
        LOOT("Loot & runs"), MAP("Map"), VISUAL("Visual"), SETTINGS("Settings"),
    }

    // ───────────────────────── Layout ─────────────────────────
    /** Own GUI size (Settings > Interface): 0 = same as the game. */
    private val k: Float
        get() {
            val size = AddonsConfig.data.guiSize
            val game = Minecraft.getInstance().window.guiScale.toFloat()
            return if (size <= 0 || game <= 0f) 1f else size / game
        }
    private val vw get() = (width / k).toInt()
    private val vh get() = (height / k).toInt()
    private val pw get() = min(640, vw - 16)
    private val ph get() = min(330, vh - 16)
    private val px get() = ((vw - pw) / 2 + AddonsConfig.data.guiOffX).coerceIn(0, (vw - pw).coerceAtLeast(0))
    private val py get() = ((vh - ph) / 2 + AddonsConfig.data.guiOffY).coerceIn(0, (vh - ph).coerceAtLeast(0))

    /** Dragging the menu by its top bar: where the mouse grabbed it, relative to the offset. */
    private var winDrag: IntArray? = null
    private val headH = 22
    private val tabsH = 18
    private val topH = headH + tabsH

    /** The list of features, the options and the panel only fit side by side in a wide menu. */
    private val wide get() = pw >= 600
    /** In a narrow menu, a feature with a preview shows it instead of the list. */
    private val swapped get() = !wide && look() != null && !listBack
    private val listW get() = if (searchText.isNotBlank() || swapped) 0 else 124
    private val detailW get() = when {
        look() != null -> if (wide || swapped) 150 else 0
        !AddonsConfig.data.guiDetailPanel -> 0
        searchText.isNotBlank() -> if (pw >= 380) 150 else 0
        else -> if (wide) 150 else 0
    }

    private val cx get() = px + 10 + (if (listW > 0) listW + 10 else 0)
    private val cw get() = px + pw - 10 - cx - (if (detailW > 0) detailW + 10 else 0)
    private val viewTop get() = py + topH + 6 + openShift
    private val viewBottom get() = py + ph - 6 + openShift
    private val viewH get() = viewBottom - viewTop

    private class Item(
        val h: Int,
        val label: String = "",
        val desc: String = "",
        val searchable: Boolean = label.isNotEmpty(),
        /** Starts a feature: the rows after it, up to the next one, are its options. */
        val feature: Boolean = false,
        /** Name of the group of options that starts here. */
        val heading: String = "",
        /** Features without switches: a number to show next to the name. */
        val count: Int = 0,
        /** Switches: whether it's on, for the count next to the feature in the list. */
        val isOn: (() -> Boolean)? = null,
        val draw: (ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int) -> Unit,
        val click: (mx: Int, my: Int, x: Int, y: Int, w: Int, button: Int) -> Boolean = { _, _, _, _, _, _ -> false },
    )

    // ───────────────────────── State ─────────────────────────
    private val fnt get() = Minecraft.getInstance().font
    private var cat = Cat.entries.firstOrNull { it.name == AddonsConfig.data.guiLastCategory } ?: Cat.PARTY
    private var scroll = 0
    private var curMx = 0
    private var curMy = 0
    private var hoverDesc = ""
    private var nameText = ""
    private var searchText = ""
    private var status = ""
    private var statusColor = C.MUTED
    private var statusUntil = 0L
    private val drawnFields = HashSet<TextField>()
    private var dragSlider: ((Int) -> Unit)? = null
    private var dragTrack = intArrayOf(0, 1)
    // ───────────────────────── Animation ─────────────────────────
    private val anim = HashMap<String, Float>()
    private var lastFrameNs = 0L
    private var frameDt = 0f
    private val openedAt = System.nanoTime()
    private var tabSwitchedAt = 0L
    private val animOn get() = AddonsConfig.data.guiAnimations
    private val animSpeed get() = AddonsConfig.data.guiAnimSpeed.coerceIn(25, 300) / 100f

    /** Moves the animated value [key] towards [target] (exponential, frame-rate independent) and returns it. */
    private fun ease(key: String, target: Float, rate: Float = 16f): Float {
        if (!animOn) { anim[key] = target; return target }
        val cur = anim[key] ?: target
        val k = 1f - kotlin.math.exp(-frameDt * rate * animSpeed)
        val v = if (kotlin.math.abs(target - cur) < 0.002f) target else cur + (target - cur) * k
        anim[key] = v
        return v
    }

    /** 0..1 progress of a one-shot animation that started at [startNs] and lasts [ms] (ease-out). */
    private fun progress(startNs: Long, ms: Float): Float {
        if (!animOn) return 1f
        val t = ((System.nanoTime() - startNs) / 1_000_000f / (ms / animSpeed)).coerceIn(0f, 1f)
        return 1f - (1f - t) * (1f - t) * (1f - t)
    }

    /** The panel slides up a few pixels when the menu opens. */
    private val openShift: Int get() = ((1f - progress(openedAt, 200f)) * 8f).roundToInt()

    /** Uppercase text with one extra pixel between letters, like game menu tabs. */
    private fun spacedWidth(t: String) = t.sumOf { fnt.width(it.toString()) + 1 } - 1
    private fun spaced(ctx: GuiGraphicsExtractor, t: String, x: Int, y: Int, color: Int) {
        var xx = x
        for (ch in t) { ctx.text(fnt, ch.toString(), xx, y, color, sh); xx += fnt.width(ch.toString()) + 1 }
    }

    private val tabRects = HashMap<Cat, IntArray>()
    private var hudButton = intArrayOf(0, 0, 0, 0)
    private var hoverLabel = ""

    private val version = FabricLoader.getInstance().getModContainer("tripleaddons").map { it.metadata.version.friendlyString }.orElse("") + if (Edition.cheater) " cheater" else ""

    private class Toggle(val id: String, val label: String, val desc: String, val read: () -> Boolean, val write: (Boolean) -> Unit)

    private val tAutoKick = Toggle("enabled", "Auto-kick enabled", "Kicks blacklisted players when they join your party. You need to be the leader", { AddonsConfig.data.enabled }) {
        AddonsConfig.data.enabled = it
    }
    private val tPartyFinder = Toggle("pf", "Party Finder only", "Only checks Party Finder joins. Turn it off to check every join", { AddonsConfig.data.onlyPartyFinder }) {
        AddonsConfig.data.onlyPartyFinder = it
    }
    private val tAnnounce = Toggle("announce", "Announce in party chat", "Sends your message to the party before kicking", { AddonsConfig.data.announceInParty }) {
        AddonsConfig.data.announceInParty = it
    }
    private val tFinder = Toggle("finder", "Party Finder menu", "The parties in a list, with the classes they need. The ones that need yours go first", { AddonsConfig.data.finderList }) {
        AddonsConfig.data.finderList = it
    }
    private val tFinderStats = Toggle("finderstats", "Stats of each player", "Rest the mouse on a party to see their Catacombs level and best time", { AddonsConfig.data.finderStats }) {
        AddonsConfig.data.finderStats = it
    }
    private val tPlayerInfo = Toggle("playerinfo", "Player info", "When someone joins your party: their time, runs and secrets, for the floor and class they come to play. Leave the mouse over the message to see the rest", { AddonsConfig.data.playerInfo }) {
        AddonsConfig.data.playerInfo = it
    }
    private val tInfoFinder = Toggle("playerinfopf", "Party Finder only", "Not for the people you invite", { AddonsConfig.data.playerInfoFinder }) {
        AddonsConfig.data.playerInfoFinder = it
    }
    private val tInfoGear = Toggle("playerinfogear", "Missing items", "Says if they don't have Wither Impact, Terminator, Gyro or a Golden Dragon", { AddonsConfig.data.playerInfoGear }) {
        AddonsConfig.data.playerInfoGear = it
    }
    private val tInfoButtons = Toggle("playerinfobuttons", "Kick and blacklist", "Two buttons in the message. Nothing happens until you click", { AddonsConfig.data.playerInfoButtons }) {
        AddonsConfig.data.playerInfoButtons = it
    }
    private fun nextInfoFloor(step: Int) {
        val at = PlayerInfo.FLOORS.indexOf(AddonsConfig.data.playerInfoFloor).coerceAtLeast(0)
        AddonsConfig.data.playerInfoFloor = PlayerInfo.FLOORS[Math.floorMod(at + step, PlayerInfo.FLOORS.size)]
    }
    private val tGreeter = Toggle("greeter", "Greeter", "Says hi in party chat when someone joins from Party Finder", { AddonsConfig.data.greeterEnabled }) {
        AddonsConfig.data.greeterEnabled = it
    }
    private val tFarewell = Toggle("farewell", "Farewell", "Sends a message to party chat when the run ends", { AddonsConfig.data.farewellEnabled }) {
        AddonsConfig.data.farewellEnabled = it
    }
    private val tChatCmds = Toggle("chatcmds", "Chat commands", "Your party writes !warp or !f7 in the chat and it happens. Turn off the ones of your other mods or you will answer twice", { AddonsConfig.data.chatCommands }) {
        AddonsConfig.data.chatCommands = it
    }
    private val tFaces = Toggle("chatfaces", "Chat faces", "Write o/ or :cat: in the chat and the face is sent. Everybody sees it, also without the mod", { AddonsConfig.data.chatFaces }) {
        AddonsConfig.data.chatFaces = it
    }
    private val faceToggles = ChatFaces.FACES.map { f ->
        Toggle("face:${f.shortcut}", "${f.shortcut}   ${f.text}", "Turn it off to send ${f.shortcut} as you write it", { ChatFaces.isOn(f) }) { ChatFaces.setOn(f, it) }
    }
    private val tCmdParty = Toggle("cmdparty", "In party chat", "Commands written in party chat", { AddonsConfig.data.chatCommandsParty }) {
        AddonsConfig.data.chatCommandsParty = it
    }
    private val tCmdPrivate = Toggle("cmdprivate", "In private messages", "Commands sent to you in private", { AddonsConfig.data.chatCommandsPrivate }) {
        AddonsConfig.data.chatCommandsPrivate = it
    }
    private val tCmdGuild = Toggle("cmdguild", "In guild chat", "Commands written in guild chat", { AddonsConfig.data.chatCommandsGuild }) {
        AddonsConfig.data.chatCommandsGuild = it
    }
    private val tCmdCoop = Toggle("cmdcoop", "In co-op chat", "Commands written in co-op chat", { AddonsConfig.data.chatCommandsCoop }) {
        AddonsConfig.data.chatCommandsCoop = it
    }
    private val tDowntime = Toggle("cmddt", "!dt", "Whoever writes !dt gets a break after the run: you see who and why, and the auto requeue stops. !undt takes it back", { AddonsConfig.data.chatDowntime }) {
        AddonsConfig.data.chatDowntime = it
    }
    private val tDowntimeTell = Toggle("cmddttell", "Tell the party", "Also writes who needs downtime in party chat", { AddonsConfig.data.chatDowntimeTell }) {
        AddonsConfig.data.chatDowntimeTell = it
    }
    private val tRequeue = Toggle("autorequeue", "Auto requeue", "Starts the same floor again when the run ends, if you lead the party. It sends the command for you, so use it at your own risk", { AddonsConfig.data.autoRequeue }) {
        AddonsConfig.data.autoRequeue = it
    }
    private val tRequeueFull = Toggle("requeuefull", "Only with the same party", "No requeue if someone left since the run started", { AddonsConfig.data.requeueFullParty }) {
        AddonsConfig.data.requeueFullParty = it
    }
    private val tRequeueWait = Toggle("requeuewait", "Wait for open menus", "The countdown stops while you have a chest or another menu open", { AddonsConfig.data.requeueWaitMenus }) {
        AddonsConfig.data.requeueWaitMenus = it
    }
    private val tDiorite = Toggle("diorite", "I hate diorite", "Turns the F7 pillars into colored glass", { AddonsConfig.data.iHateDiorite }) {
        AddonsConfig.data.iHateDiorite = it
    }
    private val tBats = Toggle("bats", "Bat tracer", "Points you to nearby bats", { AddonsConfig.data.batTracer }) {
        AddonsConfig.data.batTracer = it
    }
    private val tBatLine = Toggle("batline", "Tracer line", "Draws a line from your crosshair to each bat", { AddonsConfig.data.batTracerLine }) {
        AddonsConfig.data.batTracerLine = it
    }
    private val tBatHighlight = Toggle("bathl", "Bat highlight", "Outlines each bat", { AddonsConfig.data.batHighlight }) {
        AddonsConfig.data.batHighlight = it
    }
    private val tWebhook = Toggle("webhook", "Discord webhook", "Posts to Discord when you add or remove someone from the blacklist", { AddonsConfig.data.webhookEnabled }) {
        AddonsConfig.data.webhookEnabled = it
    }
    private val tP3 = Toggle("p3", "P3 stats", "Terminals, devices and levers done by each player, in your chat", { AddonsConfig.data.p3Stats }) {
        AddonsConfig.data.p3Stats = it
    }
    private val tGate = Toggle("gatemarker", "Mark the gate", "The gate of your section, while nobody has destroyed it", { AddonsConfig.data.gateMarker }) {
        AddonsConfig.data.gateMarker = it
    }
    private val tSimon = Toggle("simonsays", "Simon Says solver", "Marks the buttons in the order you have to press them", { AddonsConfig.data.simonSays }) {
        AddonsConfig.data.simonSays = it
    }
    private val tSimonNumbers = Toggle("simonnumbers", "Button numbers", "The number of each button, over it", { AddonsConfig.data.simonNumbers }) {
        AddonsConfig.data.simonNumbers = it
    }
    private val tSimonSkip = Toggle("simonskip", "Skipped start", "For when your team starts it with extra clicks. The first of the three lanterns is left out", { AddonsConfig.data.simonSkip }) {
        AddonsConfig.data.simonSkip = it
    }
    private val tSimonBroke = Toggle("simonbroke", "SS broke alert", "Popup when somebody fails and it has to be started again", { AddonsConfig.data.simonBroke }) {
        AddonsConfig.data.simonBroke = it
    }
    private val tI4Helper = Toggle("i4helper", "I4 helper", "Marks the block to shoot while you are on the plate", { AddonsConfig.data.i4Helper }) {
        AddonsConfig.data.i4Helper = it
    }
    private val tI4Aim = Toggle("i4aim", "Where to aim", "A cross where your crosshair goes. With a Terminator it covers two blocks when it can", { AddonsConfig.data.i4Aim }) {
        AddonsConfig.data.i4Aim = it
    }
    private val tI4Next = Toggle("i4next", "Where to aim next", "A small square where most of the blocks left are", { AddonsConfig.data.i4Next }) {
        AddonsConfig.data.i4Next = it
    }
    private val tI4Hit = Toggle("i4hit", "Blocks already hit", "Marks the ones that are done", { AddonsConfig.data.i4Hit }) {
        AddonsConfig.data.i4Hit = it
    }
    private val tI4Count = Toggle("i4count", "I4 count", "Blocks hit out of nine, over the device", { AddonsConfig.data.i4Count }) {
        AddonsConfig.data.i4Count = it
    }
    private val tI4 = Toggle("i4", "I4 alert", "Popup when someone finishes I4", { AddonsConfig.data.i4Alert }) {
        AddonsConfig.data.i4Alert = it
    }
    private val tMasks = Toggle("masks", "Mask & pet timers", "Cooldowns of Bonzo's Mask, Spirit Mask and Phoenix", { AddonsConfig.data.maskTimers }) {
        AddonsConfig.data.maskTimers = it
    }
    private val tMasksDungeon = Toggle("masksdungeon", "Only in dungeons", "Hides the timers outside dungeons", { AddonsConfig.data.maskTimersDungeonOnly }) {
        AddonsConfig.data.maskTimersDungeonOnly = it
    }
    private val tMasksAlways = Toggle("masksalways", "Show when ready", "Keeps your items on screen when they're off cooldown", { AddonsConfig.data.maskTimersAlways }) {
        AddonsConfig.data.maskTimersAlways = it
    }
    private val tMasksNames = Toggle("masksnames", "Show names", "Shows the name of each item", { AddonsConfig.data.maskTimersNames }) {
        AddonsConfig.data.maskTimersNames = it
    }
    private val tMasksInvuln = Toggle("masksinvuln", "Invincibility timer", "Countdown of how long you can't die after a mask or Phoenix saves you", { AddonsConfig.data.maskInvulnHud }) {
        AddonsConfig.data.maskInvulnHud = it
    }
    private val tMasksProcSound = Toggle("masksproc", "Sound when used", "Plays a sound when a mask or Phoenix saves you", { AddonsConfig.data.maskProcSound }) {
        AddonsConfig.data.maskProcSound = it
    }

    private fun maskAlwaysLabel(): String = when {
        !AddonsConfig.data.maskTimersAlways -> "Off"
        AddonsConfig.data.maskTimersAlwaysBossOnly -> "Only in boss"
        else -> "Always"
    }

    private fun stepMaskAlways(dir: Int) {
        val d = AddonsConfig.data
        val cur = if (!d.maskTimersAlways) 0 else if (d.maskTimersAlwaysBossOnly) 2 else 1
        val next = (cur + dir + 3) % 3
        d.maskTimersAlways = next != 0
        d.maskTimersAlwaysBossOnly = next == 2
    }

    private val tMasksSound = Toggle("maskssound", "Sound when ready", "Plays a sound when a cooldown ends", { AddonsConfig.data.maskReadySound }) {
        AddonsConfig.data.maskReadySound = it
    }
    private val tStar = Toggle("starmobs", "Starred mobs", "Highlights starred mobs while you clear", { AddonsConfig.data.starMobs }) {
        AddonsConfig.data.starMobs = it
    }
    private val tStarInvisible = Toggle("starinvisible", "Invisible mobs", "Also shows Shadow Assassins and Fels before they appear", { AddonsConfig.data.starMobsInvisible }) {
        AddonsConfig.data.starMobsInvisible = it
    }
    private val tStarMini = Toggle("starmini", "Mini-bosses", "Gives mini-bosses their own color", { AddonsConfig.data.starMobsMini }) {
        AddonsConfig.data.starMobsMini = it
    }
    private val tStarFel = Toggle("starfel", "Fels", "Gives starred Fels their own color", { AddonsConfig.data.starMobsFel }) {
        AddonsConfig.data.starMobsFel = it
    }
    private val tStarFlash = Toggle("starflash", "Flash when found", "New starred mobs flash white for a moment", { AddonsConfig.data.starMobsFlash }) {
        AddonsConfig.data.starMobsFlash = it
    }
    private val tStarPulse = Toggle("starpulse", "Pulse", "Makes the color fade in and out", { AddonsConfig.data.starMobsPulse }) {
        AddonsConfig.data.starMobsPulse = it
    }
    private val tStarHud = Toggle("starhud", "Counter HUD", "Starred mobs left near you and the closest mini-boss", { AddonsConfig.data.starMobsHud }) {
        AddonsConfig.data.starMobsHud = it
    }
    private val tTeamHistory = Toggle("teamhistory", "Runs with teammates", "When someone joins your party: how many runs you've done together, your times and their deaths. From your run history", { AddonsConfig.data.teammateHistory }) {
        AddonsConfig.data.teammateHistory = it
    }
    private val tSecretTeam = Toggle("secretteam", "Your team's secrets", "Also sounds when someone else gets a secret in your room", { AddonsConfig.data.secretChimeTeam }) {
        AddonsConfig.data.secretChimeTeam = it
    }
    private val tSecretChime = Toggle("secretchime", "Secret sound", "A sound as soon as you click a secret, take an item or kill a bat", { AddonsConfig.data.secretChime }) {
        AddonsConfig.data.secretChime = it
        if (it) dev.triplea.addons.feature.DungeonQol.playChime()
    }
    private val tBloodTimer = Toggle("bloodtimer", "Blood times", "In chat: how long the Watcher took to spawn the blood, and how long it took to clear", { AddonsConfig.data.bloodTimer }) {
        AddonsConfig.data.bloodTimer = it
    }
    private val tLeapMenu = Toggle("leapmenu", "Leap menu", "Each class always in the same corner. Turn off the leap menu of your other mods", { AddonsConfig.data.leapMenu }) {
        AddonsConfig.data.leapMenu = it
    }
    private val tLeapKeys = Toggle("leapkeys", "Number keys", "Your hotbar keys 1 to 4 leap to each teammate", { AddonsConfig.data.leapKeys }) {
        AddonsConfig.data.leapKeys = it
    }
    private val tLeapMsg = Toggle("leapmsg", "Party message", "Tells your party who you leaped to", { AddonsConfig.data.leapMessage }) {
        AddonsConfig.data.leapMessage = it
    }
    private val tBloodHelper = Toggle("bloodhelper", "Blood helper", "When to kill each mob of the Watcher", { AddonsConfig.data.bloodHelper }) {
        AddonsConfig.data.bloodHelper = it
    }
    private val tBloodLane = Toggle("bloodlane", "Blood HUD", "The first four mobs and the time until you should hit them", { AddonsConfig.data.bloodLane }) {
        AddonsConfig.data.bloodLane = it
    }
    private val tBloodMarkers = Toggle("bloodmarkers", "Marks in the room", "Where each mob appears. The frame closes when it's time to hit", { AddonsConfig.data.bloodMarkers }) {
        AddonsConfig.data.bloodMarkers = it
    }
    private val tBloodHeads = Toggle("bloodheads", "Timer on each mob", "After the first four, the time goes over each head while it flies", { AddonsConfig.data.bloodHeadTimer }) {
        AddonsConfig.data.bloodHeadTimer = it
    }
    private val tBloodPopup = Toggle("bloodpopup", "Kill alert", "Big text when the first four mobs can die", { AddonsConfig.data.bloodPopup }) {
        AddonsConfig.data.bloodPopup = it
    }
    private val tLivid = Toggle("livid", "Livid solver", "Marks the real Livid in F5 and M5", { AddonsConfig.data.lividSolver }) {
        AddonsConfig.data.lividSolver = it
    }
    private val tLividOutline = Toggle("lividoutline", "Livid outline", "Outlines the real one in his color, also behind the others", { AddonsConfig.data.lividOutline }) {
        AddonsConfig.data.lividOutline = it
    }
    private val tLividLine = Toggle("lividline", "Line to Livid", "Draws a line from your crosshair to the real one", { AddonsConfig.data.lividLine }) {
        AddonsConfig.data.lividLine = it
    }
    private val tLividHide = Toggle("lividhide", "Hide the others", "The wrong Livids and their names disappear from your screen. They still hit you", { AddonsConfig.data.lividHideWrong }) {
        AddonsConfig.data.lividHideWrong = it
    }
    private val tLividHealth = Toggle("lividhealth", "Health over Livid", "The health of the real one over his head", { AddonsConfig.data.lividHealth }) {
        AddonsConfig.data.lividHealth = it
    }
    private val tLividTimer = Toggle("lividtimer", "Invincibility timer", "Time until Livid can be hurt. Move it in Edit HUD", { AddonsConfig.data.lividTimer }) {
        AddonsConfig.data.lividTimer = it
    }
    private val tPzPuzzles = Toggle("puzzles", "Puzzle solvers", "Shows the answer of each puzzle room while you are in it", { AddonsConfig.data.puzzles }) {
        AddonsConfig.data.puzzles = it
    }
    private val tPzWater = Toggle("puzzlewater", "Water Board", "Which lever to pull and the time left for each one", { AddonsConfig.data.puzzleWater }) {
        AddonsConfig.data.puzzleWater = it
    }
    private val tPzWaterFast = Toggle("puzzlewaterfast", "Fastest water", "The answer that ends first. Off, the one with fewer pulls", { AddonsConfig.data.puzzleWaterFast }) {
        AddonsConfig.data.puzzleWaterFast = it
    }
    private val tPzWaterLine = Toggle("puzzlewaterline", "Line to the lever", "From your crosshair to the next lever", { AddonsConfig.data.puzzleWaterLine }) {
        AddonsConfig.data.puzzleWaterLine = it
    }
    private val tPzWaterSound = Toggle("puzzlewatersound", "Water sound", "Sounds when it is time to pull", { AddonsConfig.data.puzzleWaterSound }) {
        AddonsConfig.data.puzzleWaterSound = it
    }
    private val tPzIceFill = Toggle("puzzleicefill", "Ice Fill", "The way over the ice. If you leave it, it finds a new one from where you are", { AddonsConfig.data.puzzleIceFill }) {
        AddonsConfig.data.puzzleIceFill = it
    }
    private val tPzIcePath = Toggle("puzzleicepath", "Ice Path", "Where the silverfish has to go", { AddonsConfig.data.puzzleIcePath }) {
        AddonsConfig.data.puzzleIcePath = it
    }
    private val tPzBoulder = Toggle("puzzleboulder", "Boulder", "The buttons to press. After a wrong one it finds another way", { AddonsConfig.data.puzzleBoulder }) {
        AddonsConfig.data.puzzleBoulder = it
    }
    private val tPzBoulderFast = Toggle("puzzleboulderfast", "Fewest boulders", "Looks for an answer with fewer buttons than the usual one", { AddonsConfig.data.puzzleBoulderFast }) {
        AddonsConfig.data.puzzleBoulderFast = it
    }
    private val tPzBoulderNext = Toggle("puzzlebouldernext", "One boulder at a time", "Only the next button", { AddonsConfig.data.puzzleBoulderNext }) {
        AddonsConfig.data.puzzleBoulderNext = it
    }
    private val tPzBlaze = Toggle("puzzleblaze", "Blazes", "The order to kill them", { AddonsConfig.data.puzzleBlaze }) {
        AddonsConfig.data.puzzleBlaze = it
    }
    private val tPzBlazeAim = Toggle("puzzleblazeaim", "Wrong blaze", "The blaze you aim at turns red if it isn't the next one", { AddonsConfig.data.puzzleBlazeAim }) {
        AddonsConfig.data.puzzleBlazeAim = it
    }
    private val tPzBeams = Toggle("puzzlebeams", "Creeper Beams", "Each pair of lanterns in its own color. Aim at one to see the other", { AddonsConfig.data.puzzleBeams }) {
        AddonsConfig.data.puzzleBeams = it
    }
    private val tPzWeirdos = Toggle("puzzleweirdos", "Three Weirdos", "The right chest, and who you still have to talk to", { AddonsConfig.data.puzzleWeirdos }) {
        AddonsConfig.data.puzzleWeirdos = it
    }
    private val tPzTtt = Toggle("puzzletictactoe", "Tic Tac Toe", "The best move", { AddonsConfig.data.puzzleTicTacToe }) {
        AddonsConfig.data.puzzleTicTacToe = it
    }
    private val tPzQuiz = Toggle("puzzlequiz", "Quiz", "The right answer, and the time until you can press it. If it doesn't know one it tells you, and saves it when you get it right", { AddonsConfig.data.puzzleQuiz }) {
        AddonsConfig.data.puzzleQuiz = it
    }
    private val tPzMaze = Toggle("puzzlemaze", "Teleport Maze", "The pad to take, and the ones you have used", { AddonsConfig.data.puzzleMaze }) {
        AddonsConfig.data.puzzleMaze = it
    }
    private val tPzThrough = Toggle("puzzlethrough", "See through blocks", "Outlines and lines also show behind blocks", { AddonsConfig.data.puzzleThrough }) {
        AddonsConfig.data.puzzleThrough = it
    }
    private val tPzTracer = Toggle("puzzletracer", "Line to the next one", "From your crosshair to what you have to do now. Water Board has its own", { AddonsConfig.data.puzzleLines }) {
        AddonsConfig.data.puzzleLines = it
    }
    private val tPzTimes = Toggle("puzzletimes", "Puzzle times", "How long each one took and your best, in chat", { AddonsConfig.data.puzzleTimes }) {
        AddonsConfig.data.puzzleTimes = it
    }
    private val tPzDraft = Toggle("puzzledraft", "Draft button", "When a puzzle fails, a button in chat to take an Architect's First Draft from your sacks", { AddonsConfig.data.puzzleDraft }) {
        AddonsConfig.data.puzzleDraft = it
    }
    private val tThorn = Toggle("thorn", "Thorn helper", "Spirit Bear and Spirit Bow in F4 and M4", { AddonsConfig.data.thornHelper }) {
        AddonsConfig.data.thornHelper = it
    }
    private val tThornHud = Toggle("thornhud", "Thorn HUD", "Kills until the bear, when it appears, and where the bow is or who has it", { AddonsConfig.data.thornHud }) {
        AddonsConfig.data.thornHud = it
    }
    private val tThornOutline = Toggle("thornoutline", "Thorn outline", "Outlines Thorn", { AddonsConfig.data.thornOutline }) {
        AddonsConfig.data.thornOutline = it
    }
    private val tThornBears = Toggle("thornbears", "Bear outline", "Outlines the Spirit Bears", { AddonsConfig.data.thornBears }) {
        AddonsConfig.data.thornBears = it
    }
    private val tThornBow = Toggle("thornbow", "Mark the bow", "A box where the Spirit Bow is", { AddonsConfig.data.thornBow }) {
        AddonsConfig.data.thornBow = it
    }
    private val tThornBowLine = Toggle("thornbowline", "Line to the bow", "Draws a line from your crosshair to the Spirit Bow", { AddonsConfig.data.thornBowLine }) {
        AddonsConfig.data.thornBowLine = it
    }
    private val tThornBowAlert = Toggle("thornbowalert", "Bow alert", "Big text when the Spirit Bow drops", { AddonsConfig.data.thornBowAlert }) {
        AddonsConfig.data.thornBowAlert = it
    }
    private val tThornLast = Toggle("thornlast", "Last bear alert", "When Thorn has one hit left, so you are ready for the last bear", { AddonsConfig.data.thornLastBear }) {
        AddonsConfig.data.thornLastBear = it
    }
    private val tThornSound = Toggle("thornsound", "Thorn sound", "A sound with each alert", { AddonsConfig.data.thornSound }) {
        AddonsConfig.data.thornSound = it
    }
    private val tTerracotta = Toggle("terracotta", "Terracotta timer", "The time until each terracotta comes back, where it died", { AddonsConfig.data.terracottaTimer }) {
        AddonsConfig.data.terracottaTimer = it
    }
    private val tBossTimers = Toggle("bosstimers", "Boss timers", "When the next thing of each boss happens, in F7 and M7", { AddonsConfig.data.bossTimers }) {
        AddonsConfig.data.bossTimers = it
    }
    private val tTimerPad = Toggle("timerpad", "Storm pad", "Repeats every second while Storm is alive", { AddonsConfig.data.timerPad }) {
        AddonsConfig.data.timerPad = it
    }
    private val tTimerPillar = Toggle("timerpillar", "Purple pillar", "Until the moment to crush Storm under the purple pillar", { AddonsConfig.data.timerPillar }) {
        AddonsConfig.data.timerPillar = it
    }
    private val tTimerPillarSound = Toggle("timerpillarsound", "Pillar sound", "A sound when the pillar time is over", { AddonsConfig.data.timerPillarSound }) {
        AddonsConfig.data.timerPillarSound = it
    }
    private val tTimerLightning = Toggle("timerlightning", "Storm lightning", "Until Storm's first lightning", { AddonsConfig.data.timerLightning }) {
        AddonsConfig.data.timerLightning = it
    }
    private val tTimerTerminals = Toggle("timerterminals", "Terminals", "Until terminals and devices can be done", { AddonsConfig.data.timerTerminals }) {
        AddonsConfig.data.timerTerminals = it
    }
    private val tTimerGoldor = Toggle("timergoldor", "Goldor", "Goldor hits every 3 seconds during the terminals", { AddonsConfig.data.timerGoldor }) {
        AddonsConfig.data.timerGoldor = it
    }
    private val tTimerNecron = Toggle("timernecron", "Necron", "Until the floor drops at the start of Necron", { AddonsConfig.data.timerNecron }) {
        AddonsConfig.data.timerNecron = it
    }
    private val tTimerNames = Toggle("timernames", "Names", "The name next to each time", { AddonsConfig.data.timerNames }) {
        AddonsConfig.data.timerNames = it
    }
    private val tTimerBars = Toggle("timerbars", "Bars", "A thin bar under each time that empties", { AddonsConfig.data.timerBars }) {
        AddonsConfig.data.timerBars = it
    }
    private val tRelic = Toggle("kingrelic", "King relic", "Helps you with the relics of M7", { AddonsConfig.data.kingRelic }) {
        AddonsConfig.data.kingRelic = it
    }
    private val tRelicSpawn = Toggle("relicspawn", "Relic message", "A line in your chat when the relics appear", { AddonsConfig.data.relicSpawnChat }) {
        AddonsConfig.data.relicSpawnChat = it
    }
    private val tRelicPlaces = Toggle("relicplaces", "Mark the relics", "Where each one appears, until somebody picks it up", { AddonsConfig.data.relicPlaces }) {
        AddonsConfig.data.relicPlaces = it
    }
    private val tRelicCauldron = Toggle("reliccauldron", "Mark your cauldron", "The cauldron of the relic you carry", { AddonsConfig.data.relicCauldron }) {
        AddonsConfig.data.relicCauldron = it
    }
    private val tRelicLine = Toggle("relicline", "Line to your cauldron", "Draws a line from your crosshair to it", { AddonsConfig.data.relicLine }) {
        AddonsConfig.data.relicLine = it
    }
    private val tRelicSound = Toggle("relicsound", "Relic sound", "A sound when the relics appear", { AddonsConfig.data.relicSound }) {
        AddonsConfig.data.relicSound = it
    }
    private val tRelicChat = Toggle("relicchat", "Your relic time", "In chat: how long you took to place it, and your PB", { AddonsConfig.data.relicChat }) {
        AddonsConfig.data.relicChat = it
    }
    private val tRelicTeam = Toggle("relicteam", "Times of the team", "In chat: how long each player took, when all five are placed", { AddonsConfig.data.relicTeam }) {
        AddonsConfig.data.relicTeam = it
    }
    private val tLagHud = Toggle("laghud", "Lag detector", "Tells you when the server stops and for how long", { AddonsConfig.data.lagHud }) {
        AddonsConfig.data.lagHud = it
    }
    private val tLagAlways = Toggle("lagalways", "Always show TPS", "Shows the speed of the server when there's no lag. 20 is normal", { AddonsConfig.data.lagAlways }) {
        AddonsConfig.data.lagAlways = it
    }
    private val tLagSummary = Toggle("lagsummary", "Lag of the run", "In chat: how much time the server's lag took from your run", { AddonsConfig.data.lagSummary }) {
        AddonsConfig.data.lagSummary = it
    }
    private val BLOOD_SOUNDS = arrayOf("Off", "First four", "Every mob")
    private val AUTO_CLEAN = listOf(0 to "Never", 7 to "After 7 days", 30 to "After 30 days", 90 to "After 90 days")
    private fun stepAutoClean(dir: Int) {
        val i = AUTO_CLEAN.indexOfFirst { it.first == AddonsConfig.data.runAutoCleanDays }.coerceAtLeast(0)
        AddonsConfig.data.runAutoCleanDays = AUTO_CLEAN[(i + dir + AUTO_CLEAN.size) % AUTO_CLEAN.size].first
    }
    private val tRunHistory = Toggle("runhistory", "Run history", "Saves your runs with splits, score, deaths and team", { AddonsConfig.data.runHistory }) {
        AddonsConfig.data.runHistory = it
    }
    private val tRecap = Toggle("runrecap", "Run recap", "When the run ends: the rooms, secrets, terminals and deaths of each player, in your chat. Leave the mouse over a name to see the rest", { AddonsConfig.data.runRecap }) {
        AddonsConfig.data.runRecap = it
    }
    private val tRecapSecrets = Toggle("runrecapsecrets", "Secrets of each player", "Yours from /secretcount, the ones of your party from the API of Hypixel. Both are asked when the run starts and when it ends", { AddonsConfig.data.runRecapSecrets }) {
        AddonsConfig.data.runRecapSecrets = it
    }
    private val tRecapOpen = Toggle("runrecapopen", "Open the map", "Also opens the map of the run with who cleared each room", { AddonsConfig.data.runRecapOpen }) {
        AddonsConfig.data.runRecapOpen = it
    }
    private val tRunTimer = Toggle("runtimer", "Run timer HUD", "Floor, time and current part of the run", { AddonsConfig.data.runTimerHud }) {
        AddonsConfig.data.runTimerHud = it
    }
    private val tSplits = Toggle("splits", "Run splits HUD", "Live splits compared to your PB", { AddonsConfig.data.splitsHud }) {
        AddonsConfig.data.splitsHud = it
    }
    private val tSplitsSummary = Toggle("splitssum", "End of run summary", "Your time against your PB when the run ends. Only you see it", { AddonsConfig.data.splitsSummary }) {
        AddonsConfig.data.splitsSummary = it
    }
    private val tSplitsChat = Toggle("splitschat", "Split lines in chat", "Prints each split in your chat", { AddonsConfig.data.splitsChat }) {
        AddonsConfig.data.splitsChat = it
    }
    private val tDragonSpawn = Toggle("dragonspawn", "Dragon spawn timer", "Countdown to each dragon spawn", { AddonsConfig.data.dragonSpawnTimer }) {
        AddonsConfig.data.dragonSpawnTimer = it
    }
    private val tWorldTimer = Toggle("dragonworld", "Timer over the statue", "Shows the countdown where the dragon will spawn", { AddonsConfig.data.dragonWorldTimer }) {
        AddonsConfig.data.dragonWorldTimer = it
    }
    private val tSprayAlert = Toggle("sprayalert", "Big spray message", "Shows your message on screen when it's time to spray. Healer and Tank only", { AddonsConfig.data.sprayAlert }) {
        AddonsConfig.data.sprayAlert = it
    }
    private val tDragonEsp = Toggle("dragonesp", "Dragon outline", "Outlines each dragon in its color", { AddonsConfig.data.dragonEsp }) {
        AddonsConfig.data.dragonEsp = it
    }
    private val tDragonBoxes = Toggle("dragonboxes", "Kill boxes", "Shows the area where each dragon has to die", { AddonsConfig.data.dragonBoxes }) {
        AddonsConfig.data.dragonBoxes = it
    }
    private val tDragonHealth = Toggle("dragonhp", "Dragon health", "Shows the health above each dragon", { AddonsConfig.data.dragonHealth }) {
        AddonsConfig.data.dragonHealth = it
    }
    private val tDragonHideName = Toggle("dragonhidename", "Hide dragon names", "Without the name Hypixel puts over them, so only the health is left", { AddonsConfig.data.dragonHideName }) {
        AddonsConfig.data.dragonHideName = it
    }
    private val tDragonHealthName = Toggle("dragonhealthname", "Color in words", "Writes Red, Blue... before the health", { AddonsConfig.data.dragonHealthName }) {
        AddonsConfig.data.dragonHealthName = it
    }
    private val tRoomClear = Toggle("roomclear", "Room cleared alert", "When all the starred mobs of your room are dead", { AddonsConfig.data.roomClear }) {
        AddonsConfig.data.roomClear = it
    }
    private val tRoomClearAll = Toggle("roomclearall", "Rooms of your team too", "Off: only the rooms you are in", { AddonsConfig.data.roomClearAll }) {
        AddonsConfig.data.roomClearAll = it
    }
    private val tRoomClearSecrets = Toggle("roomclearsecrets", "Secrets left", "Under the alert, if the room still has some", { AddonsConfig.data.roomClearSecrets }) {
        AddonsConfig.data.roomClearSecrets = it
    }
    private val tDragonTracer = Toggle("dragontracer", "Dragon tracer", "A line from your crosshair to each dragon. With none alive, to where the next one appears", { AddonsConfig.data.dragonTracer }) {
        AddonsConfig.data.dragonTracer = it
    }
    private val tDragonSound = Toggle("dragonsound", "Spray sound", "Plays a sound when it's time to spray. Healer and Tank only", { AddonsConfig.data.dragonSpawnSound }) {
        AddonsConfig.data.dragonSpawnSound = it
    }
    private val tIceSpray = Toggle("icespray", "Dragon debuff HUD", "Shows which dragons have Ice Spray and for how long. Healer and Tank only", { AddonsConfig.data.iceSprayTimer }) {
        AddonsConfig.data.iceSprayTimer = it
    }
    private val tIceSprayChat = Toggle("icespraychat", "Dragon debuff in chat", "Tells you when a dragon gets Ice Spray. Healer and Tank only", { AddonsConfig.data.iceSprayChat }) {
        AddonsConfig.data.iceSprayChat = it
    }
    private val tHudSidebar = Toggle("hudsidebar", "Make room for the scoreboard", "Moves the HUD when the scoreboard gets wider", { AddonsConfig.data.hudAvoidSidebar }) {
        AddonsConfig.data.hudAvoidSidebar = it
    }
    private val tHudBg = Toggle("hudbg", "HUD background", "Adds a dark box behind HUD elements", { AddonsConfig.data.hudBackground }) {
        AddonsConfig.data.hudBackground = it
    }
    private val tFire = Toggle("fire", "Hide fire overlay", "Removes the fire from your screen", { AddonsConfig.data.hideFireOverlay }) {
        AddonsConfig.data.hideFireOverlay = it
    }
    private val tNoFront = Toggle("nofront", "No front camera", "Changing the camera skips the view that looks at your face", { AddonsConfig.data.noFrontCamera }) {
        AddonsConfig.data.noFrontCamera = it
    }
    private val tBlock = Toggle("blockoverlay", "Block overlay", "Marks the block you are looking at, instead of the thin black outline of the game", { AddonsConfig.data.blockOverlay }) {
        AddonsConfig.data.blockOverlay = it
    }
    private val tBlockSlide = Toggle("blockslide", "Slide between blocks", "Moves smoothly to the next block instead of jumping", { AddonsConfig.data.blockOverlaySlide }) {
        AddonsConfig.data.blockOverlaySlide = it
    }
    private val tBlockFull = Toggle("blockfull", "Whole block, also small ones", "Marks a full block on slabs, stairs, buttons and so on", { AddonsConfig.data.blockOverlayFullBlock }) {
        AddonsConfig.data.blockOverlayFullBlock = it
    }
    private val tBlockThrough = Toggle("blockthrough", "All edges", "Shows the edges at the back of the block too", { AddonsConfig.data.blockOverlayThrough }) {
        AddonsConfig.data.blockOverlayThrough = it
    }
    private val tBlockDungeons = Toggle("blockdungeons", "Block overlay only in dungeons", "The rest of the time you see the outline of the game", { AddonsConfig.data.blockOverlayDungeons }) {
        AddonsConfig.data.blockOverlayDungeons = it
    }
    private val tEther = Toggle("etherwarp", "Etherwarp block", "Marks the block you would go to while you sneak with an Etherwarp item", { AddonsConfig.data.etherwarp }) {
        AddonsConfig.data.etherwarp = it
    }
    private val tEtherAlways = Toggle("etheralways", "Without sneaking too", "Shows it whenever you hold the item. You still have to sneak to use it", { AddonsConfig.data.etherwarpAlways }) {
        AddonsConfig.data.etherwarpAlways = it
    }
    private val tEtherFail = Toggle("etherfail", "Show blocked", "Marks the block in another color when you can't stand there", { AddonsConfig.data.etherwarpFail }) {
        AddonsConfig.data.etherwarpFail = it
    }
    private val tEtherFull = Toggle("etherfull", "Whole block", "Marks a full block on slabs, stairs and other small ones", { AddonsConfig.data.etherwarpFullBlock }) {
        AddonsConfig.data.etherwarpFullBlock = it
    }
    private val tEtherThrough = Toggle("etherthrough", "Outline over blocks", "Nothing in front hides the outline", { AddonsConfig.data.etherwarpThrough }) {
        AddonsConfig.data.etherwarpThrough = it
    }
    private val tEtherSound = Toggle("ethersound", "Own Etherwarp sound", "Replaces the dragon sound when you Etherwarp", { AddonsConfig.data.etherwarpSound }) {
        AddonsConfig.data.etherwarpSound = it
    }
    private val tSpring = Toggle("spring", "Spring Boots jump", "Shows how high you would go with the charge you have. You see it while you sneak with the boots on", { AddonsConfig.data.springBoots }) {
        AddonsConfig.data.springBoots = it
    }
    private val tSpringMark = Toggle("springmark", "Mark the place", "A box your size where the jump ends. It stops under the ceiling", { AddonsConfig.data.springMark }) {
        AddonsConfig.data.springMark = it
    }
    private val tSpringLedge = Toggle("springledge", "Ledge you look at", "Marks where you could stand and changes color when the jump is high enough", { AddonsConfig.data.springLedge }) {
        AddonsConfig.data.springLedge = it
    }
    private val tSpringHud = Toggle("springhud", "Jump height on screen", "Blocks of the jump and of the ledge. Move it in Edit HUD", { AddonsConfig.data.springHud }) {
        AddonsConfig.data.springHud = it
    }
    private val tSpringThrough = Toggle("springthrough", "Outlines over blocks", "Nothing in front hides them", { AddonsConfig.data.springThrough }) {
        AddonsConfig.data.springThrough = it
    }
    private val tRag = Toggle("rag", "Ragnarock strength", "The Strength you get, from the stats of your own Ragnarock", { AddonsConfig.data.ragnarock }) {
        AddonsConfig.data.ragnarock = it
    }
    private val tRagHud = Toggle("raghud", "Strength on screen", "The cast, the Strength and the seconds left. Move it in Edit HUD", { AddonsConfig.data.ragnarockHud }) {
        AddonsConfig.data.ragnarockHud = it
    }
    private val tRagHeld = Toggle("ragheld", "Show it before using it", "What it would give you, while you hold it", { AddonsConfig.data.ragnarockHeld }) {
        AddonsConfig.data.ragnarockHeld = it
    }
    private val tRagChat = Toggle("ragchat", "Strength in chat", "A message only you see when the cast ends", { AddonsConfig.data.ragnarockChat }) {
        AddonsConfig.data.ragnarockChat = it
    }
    private val tRagParty = Toggle("ragparty", "Tell your party", "Sends the Strength you got to party chat", { AddonsConfig.data.ragnarockParty }) {
        AddonsConfig.data.ragnarockParty = it
    }
    private val tGyro = Toggle("gyro", "Gyro area", "Shows what the Gyrokinetic Wand would pull, 10 blocks around where you aim", { AddonsConfig.data.gyroArea }) {
        AddonsConfig.data.gyroArea = it
    }
    private val tGyroFloor = Toggle("gyrofloor", "Follow the floor", "The area goes up and down with the floor. Off = flat", { AddonsConfig.data.gyroFollowFloor }) {
        AddonsConfig.data.gyroFollowFloor = it
    }
    private val tGyroCenter = Toggle("gyrocenter", "Mark the center", "Outline of the block you aim at", { AddonsConfig.data.gyroCenter }) {
        AddonsConfig.data.gyroCenter = it
    }
    private val tGyroThrough = Toggle("gyrothrough", "Ring over blocks", "Nothing in front hides the ring", { AddonsConfig.data.gyroThrough }) {
        AddonsConfig.data.gyroThrough = it
    }
    private val tGyroCooldown = Toggle("gyrocooldown", "Gyro cooldown", "Another color and the seconds left until you can use it again", { AddonsConfig.data.gyroCooldown }) {
        AddonsConfig.data.gyroCooldown = it
    }
    private val tCustomName = Toggle("customname", "Custom name", "Your name the way you like it, on your screen", { AddonsConfig.data.customName }) {
        AddonsConfig.data.customName = it
    }
    private val tCustomCape = Toggle("customcape", "Custom cape", "Your own cape, on your screen", { AddonsConfig.data.customCape }) {
        AddonsConfig.data.customCape = it
    }
    private val tFullbright = Toggle("fullbright", "Fullbright", "Lights up everything, also at night and in caves", { AddonsConfig.data.fullbright }) {
        AddonsConfig.data.fullbright = it
    }
    private val tFullbrightDungeons = Toggle("fullbrightdungeons", "Fullbright only in dungeons", "The rest of SkyBlock keeps its light", { AddonsConfig.data.fullbrightDungeons }) {
        AddonsConfig.data.fullbrightDungeons = it
    }
    private val tSprint = Toggle("autosprint", "Auto sprint", "You sprint without holding the key", { AddonsConfig.data.autoSprint }) {
        AddonsConfig.data.autoSprint = it
    }
    private val tSprintDungeons = Toggle("autosprintdungeons", "Sprint only in dungeons", "Outside you use your sprint key as always", { AddonsConfig.data.autoSprintDungeons }) {
        AddonsConfig.data.autoSprintDungeons = it
    }
    private val tSprintNoWater = Toggle("autosprintnowater", "Not in water", "Sprinting in water makes you swim. With this you only swim if you hold the key", { AddonsConfig.data.autoSprintNoWater }) {
        AddonsConfig.data.autoSprintNoWater = it
    }
    private val tCapeElytra = Toggle("capeelytra", "On the elytra too", "Your elytra gets the cape as well. Cape files without wings keep the normal elytra", { AddonsConfig.data.capeElytra }) {
        AddonsConfig.data.capeElytra = it
    }
    private val tOwnSize = Toggle("ownsize", "Custom size", "Your player bigger or smaller. Your hitbox stays the same", { AddonsConfig.data.ownSize }) {
        AddonsConfig.data.ownSize = it
    }
    private val tShareLook = Toggle("sharelook", "Share my look", "Players with TripleAddons see the colors of your name, and your size and cape if you have access. It is saved on our server, and deleted when you turn this off", { AddonsConfig.data.sharing }) {
        SharedLooks.answer(it)
    }
    private val tShareCapeFile = Toggle("sharecapefile", "Share my cape files", "The cape you send, if you have access and once it is approved", { AddonsConfig.data.shareCapeFile }) {
        AddonsConfig.data.shareCapeFile = it
    }
    private val tSeeLooks = Toggle("seelooks", "See other players", "Shows the names, capes and sizes that other players with TripleAddons share", { AddonsConfig.data.seeLooks }) {
        AddonsConfig.data.seeLooks = it
    }
    private val tSeeMaker = Toggle("seemaker", "TripleA26's name", "The maker of the mod can change how their name is written, and you see it", { AddonsConfig.data.seeMaker }) {
        AddonsConfig.data.seeMaker = it
    }
    private val tBrand = Toggle("brandinchat", "TripleAddons in the chat", "The name of the mod in its own colors when somebody writes it", { AddonsConfig.data.brandInChat }) {
        AddonsConfig.data.brandInChat = it
    }
    private val tMageBeam = Toggle("magebeam", "Custom mage beam", "The mage beam in your style, in dungeons. Only you see it", { AddonsConfig.data.mageBeam }) {
        AddonsConfig.data.mageBeam = it
    }
    private val tBeamHide = Toggle("beamhide", "Hide the particles", "Takes away the particles of the normal beam", { AddonsConfig.data.beamHideParticles }) {
        AddonsConfig.data.beamHideParticles = it
    }
    private val tBeamHit = Toggle("beamhit", "Ring at the end", "A ring that opens where the beam ends", { AddonsConfig.data.beamHit }) {
        AddonsConfig.data.beamHit = it
    }
    private val tSlotLinks = Toggle("slotlinks", "Slot links", "Shift click a linked slot in your inventory to swap it with its hotbar slot", { AddonsConfig.data.slotLinks }) {
        AddonsConfig.data.slotLinks = it
    }
    private val tLinkByClass = Toggle("linkbyclass", "A set for each class", "Changes the links when you play another dungeon class", { AddonsConfig.data.slotLinkByClass }) {
        AddonsConfig.data.slotLinkByClass = it
    }
    private val tLinkColors = Toggle("linkcolors", "A color for each hotbar slot", "Off: all the links have the color below", { AddonsConfig.data.slotLinkColors }) {
        AddonsConfig.data.slotLinkColors = it
    }
    private val tLinkFrames = Toggle("linkframes", "Frame the slots", "A frame around the two slots, as well as the line", { AddonsConfig.data.slotLinkFrames }) {
        AddonsConfig.data.slotLinkFrames = it
    }
    private val tLinkSound = Toggle("linksound", "Sound when you swap", "A short sound with each swap", { AddonsConfig.data.slotLinkSound }) {
        AddonsConfig.data.slotLinkSound = it
    }
    private val tSky = Toggle("sky", "Night sky", "Shows the night sky. Choose where with /ta sky scope", { AddonsConfig.data.skyEnabled }) {
        AddonsConfig.data.skyEnabled = it
    }
    private val tAstral = Toggle("astral", "Astral sky", "Replaces the sky with stars and nebulas", { AddonsConfig.data.astralEnabled }) {
        AddonsConfig.data.astralEnabled = it
    }
    private val tTwinkle = Toggle("twinkle", "Star twinkle", "Makes the stars flicker", { AddonsConfig.data.astralTwinkle }) {
        AddonsConfig.data.astralTwinkle = it
    }
    private val tPlanet = Toggle("planet", "Planet", "Adds a ringed planet to the sky", { AddonsConfig.data.astralPlanet }) {
        AddonsConfig.data.astralPlanet = it
    }
    private val tImageStars = Toggle("imgstars", "Stars over picture", "Draws the stars on top of your picture", { AddonsConfig.data.astralImageStars }) {
        AddonsConfig.data.astralImageStars = it
    }

    /** "Procedural" followed by the pictures in the sky folder. */
    private fun skyChoices(): List<String> = listOf("") + SkyImages.list()

    private fun stepSkyImage(delta: Int) {
        val list = skyChoices()
        val i = list.indexOf(AddonsConfig.data.astralImage).coerceAtLeast(0)
        AddonsConfig.data.astralImage = list[(i + delta + list.size) % list.size]
    }

    private fun skyImageLabel(): String {
        val name = AddonsConfig.data.astralImage
        if (name.isBlank()) return "Procedural"
        if (SkyImages.file(name) == null) return "Missing file"
        return if (name.length > 20) name.take(18) + ".." else name
    }

    private val tProfit = Toggle("profit", "Profit tracker", "Saves what you get and spend in Catacombs chests", { AddonsConfig.data.profitTracker }) {
        AddonsConfig.data.profitTracker = it
    }
    private val tProfitHud = Toggle("profithud", "Profit HUD", "Shows your profit in dungeons and the Dungeon Hub", { AddonsConfig.data.profitHud }) {
        AddonsConfig.data.profitHud = it
    }
    private val tProfitGraph = Toggle("profitgraph", "Show graph", "Your profit chest by chest", { AddonsConfig.data.profitHudGraph }) {
        AddonsConfig.data.profitHudGraph = it
    }
    private val tProfitCosts = Toggle("profitcosts", "Show costs", "What you spent on chests, feathers and keys", { AddonsConfig.data.profitHudCosts }) {
        AddonsConfig.data.profitHudCosts = it
    }
    private val tProfitInRun = Toggle("profitinrun", "Show during runs", "Keeps the profit HUD on screen while you play", { AddonsConfig.data.profitHudInRun }) {
        AddonsConfig.data.profitHudInRun = it
    }
    private val tProfitEssence = Toggle("profitess", "Count essence", "Adds essence to your profit", { AddonsConfig.data.profitEssence }) {
        AddonsConfig.data.profitEssence = it
    }
    private val tProfitKismets = Toggle("profitkis", "Count Kismet Feathers", "Takes their price off your profit. Turn it off if you buy them with bits", { AddonsConfig.data.profitKismets }) {
        AddonsConfig.data.profitKismets = it
    }
    private val tProfitKeys = Toggle("profitkeys", "Count chest keys", "Takes the price of Dungeon Chest Keys off your profit", { AddonsConfig.data.profitKeys }) {
        AddonsConfig.data.profitKeys = it
    }
    private val tDropWebhook = Toggle("dropwh", "Post good drops to Discord", "Sends your best chest drops to your webhook", { AddonsConfig.data.dropWebhook }) {
        AddonsConfig.data.dropWebhook = it
    }
    private val tCroesusMenu = Toggle("croesusmenu", "Croesus menu", "Your runs and the profit of every chest at a glance", { AddonsConfig.data.croesusMenu }) {
        AddonsConfig.data.croesusMenu = it
    }
    private val tChestMenu = Toggle("chestmenu", "Reward chest menu", "What the chest has, what it costs and what you win", { AddonsConfig.data.chestMenu }) {
        AddonsConfig.data.chestMenu = it
    }
    private val tChestPanel = Toggle("chestpanel", "Profit next to chests", "For when you use the original menus", { AddonsConfig.data.chestPanel }) {
        AddonsConfig.data.chestPanel = it
    }
    private val tDropRare = Toggle("droprare", "Rare drops always count", "Includes Handles, scrolls, master stars and dyes below the minimum profit", { AddonsConfig.data.dropRareAlways }) {
        AddonsConfig.data.dropRareAlways = it
    }
    private val tDropChat = Toggle("dropchat", "Good drops in chat", "Shows the drop and its profit in your chat", { AddonsConfig.data.dropChat }) {
        AddonsConfig.data.dropChat = it
    }
    private val tScoreHud = Toggle("scorehud", "Score HUD", "Live score and the secrets you still need for 300", { AddonsConfig.data.scoreHud }) {
        AddonsConfig.data.scoreHud = it
    }
    private val tScoreDetail = Toggle("scoredetail", "Score breakdown", "Adds skill, explore, speed, bonus, crypts, Mimic and Prince", { AddonsConfig.data.scoreHudDetail }) {
        AddonsConfig.data.scoreHudDetail = it
    }
    private val tScoreAlert = Toggle("scorealert", "300 popup", "Popup and sound when the run reaches 300", { AddonsConfig.data.scoreAlert }) {
        AddonsConfig.data.scoreAlert = it
    }
    private val tScore270 = Toggle("score270", "270 popup", "Popup and sound when the run reaches 270", { AddonsConfig.data.score270Alert }) {
        AddonsConfig.data.score270Alert = it
    }
    private val tScorePortal = Toggle("scoreportal", "Color boss portal at 300", "Colors the Blood room portal when the run reaches 300", { AddonsConfig.data.scorePortal }) {
        AddonsConfig.data.scorePortal = it
    }
    private val tScorePortalBefore = Toggle("scoreportalred", "Red portal before 300", "Shows the portal in red until 300", { AddonsConfig.data.scorePortalBefore }) {
        AddonsConfig.data.scorePortalBefore = it
    }
    private val tScoreSpirit = Toggle("scorespirit", "Spirit pet on first death", "Counts the first death as -1 instead of -2", { AddonsConfig.data.scoreSpiritFirstDeath }) {
        AddonsConfig.data.scoreSpiritFirstDeath = it
    }
    private val tScorePaul = Toggle("scorepaul", "Force Paul (+10)", "Always adds Paul's bonus. It's normally detected for you", { AddonsConfig.data.scoreForcePaul }) {
        AddonsConfig.data.scoreForcePaul = it
    }
    private val t270Chat = Toggle("s270chat", "270 in chat", "Tells you in chat when the run reaches 270", { AddonsConfig.data.score270Chat }) {
        AddonsConfig.data.score270Chat = it
    }
    private val t300Chat = Toggle("s300chat", "300 in chat", "Tells you in chat when the run reaches 300", { AddonsConfig.data.score300Chat }) {
        AddonsConfig.data.score300Chat = it
    }
    private val t270Party = Toggle("s270party", "Tell the party at 270", "Sends your message to party chat at 270", { AddonsConfig.data.score270Party }) {
        AddonsConfig.data.score270Party = it
    }
    private val t300Party = Toggle("s300party", "Tell the party at 300", "Sends your message to party chat at 300", { AddonsConfig.data.score300Party }) {
        AddonsConfig.data.score300Party = it
    }
    private val tMap = Toggle("dmap", "Dungeon map", "Shows the dungeon map on your screen", { AddonsConfig.data.dungeonMap }) {
        AddonsConfig.data.dungeonMap = it
    }
    private val tMapChecks = Toggle("dmapchecks", "Room state", "Shows which rooms are cleared, finished or failed", { AddonsConfig.data.dungeonMapCheckmarks }) {
        AddonsConfig.data.dungeonMapCheckmarks = it
    }
    private val tMapHeads = Toggle("dmapheads", "Player heads", "Shows player heads instead of arrows", { AddonsConfig.data.dungeonMapHeads }) {
        AddonsConfig.data.dungeonMapHeads = it
    }
    private val tMapInfo = Toggle("dmapinfo", "Info under the map", "Secrets, crypts, Mimic, deaths and score below the map", { AddonsConfig.data.dungeonMapInfo }) {
        AddonsConfig.data.dungeonMapInfo = it
    }
    private val tMapBorder = Toggle("dmapborder", "Border", "Adds a thin frame around the map", { AddonsConfig.data.dungeonMapBorder }) {
        AddonsConfig.data.dungeonMapBorder = it
    }
    private val tBless = Toggle("bless", "Blessings HUD", "Shows the blessings of the run", { AddonsConfig.data.blessingsHud }) {
        AddonsConfig.data.blessingsHud = it
    }
    private val tBlessCompact = Toggle("blesscompact", "Blessings in one line", "Puts all blessings side by side", { AddonsConfig.data.blessingsCompact }) {
        AddonsConfig.data.blessingsCompact = it
    }
    private val tMapRing = Toggle("dmapring", "Class ring", "Colors the ring around each head by class", { AddonsConfig.data.dungeonMapClassRing }) {
        AddonsConfig.data.dungeonMapClassRing = it
    }
    private val tMimicMsg = Toggle("mimicmsg", "Mimic death message", "Sends your message to party chat when the Mimic dies", { AddonsConfig.data.mimicMessage }) {
        AddonsConfig.data.mimicMessage = it
    }
    private val MAP_STYLES = arrayOf("TripleAddons", "Classic")
    private val MAP_TEXT = arrayOf("Checkmarks", "Secrets", "Names", "Names + secrets")

    private val tPopupTime = Toggle("popuptime", "Run time under the popup", "Adds the run time below the popup", { AddonsConfig.data.scorePopupTime }) {
        AddonsConfig.data.scorePopupTime = it
    }

    private val tAnims = Toggle("anims", "Animations", "Animates the menu", { AddonsConfig.data.guiAnimations }) {
        AddonsConfig.data.guiAnimations = it
    }
    private val tDetail = Toggle("detail", "Detail panel", "Shows descriptions on the right instead of as tooltips", { AddonsConfig.data.guiDetailPanel }) {
        AddonsConfig.data.guiDetailPanel = it
    }
    private val tShadow = Toggle("shadow", "Text shadow", "Adds a shadow to the menu text", { AddonsConfig.data.guiTextShadow }) {
        AddonsConfig.data.guiTextShadow = it
    }
    private val tSplit = Toggle("split", "Only my dragon", "Tank gets the second dragon and Healer the first two. Other classes see them all", { AddonsConfig.data.dragonSplit }) {
        AddonsConfig.data.dragonSplit = it
    }
    private val tSprayPing = Toggle("sprayping", "Use my ping as the lead", "Uses your current ping instead of the slider", { AddonsConfig.data.sprayLeadUsePing }) {
        AddonsConfig.data.sprayLeadUsePing = it
    }

    // ───────────────────────── Text fields ─────────────────────────
    private val maxMsg = AddonsConfig.MAX_MESSAGE_LENGTH

    private val nameField = TextField(
        getText = { nameText },
        setText = { nameText = it },
        maxLength = 16,
        acceptChar = { it.code < 128 && (it.isLetterOrDigit() || it == '_') },
        onSubmit = { submit() },
    )
    private var reasonText = ""
    private val reasonField = TextField(
        getText = { reasonText },
        setText = { reasonText = it },
        maxLength = BlacklistText.MAX_REASON,
        onSubmit = { submit() },
    )
    private val searchField = TextField(getText = { searchText }, setText = { searchText = it; scroll = 0 }, maxLength = 30)
    private val kickField = messageField({ AddonsConfig.data.kickMessage }, { AddonsConfig.data.kickMessage = it })
    private val greeterField = messageField({ AddonsConfig.data.greeterMessage }, { AddonsConfig.data.greeterMessage = it })
    private val farewellField = messageField({ AddonsConfig.data.farewellMessage }, { AddonsConfig.data.farewellMessage = it })
    private val popup300Field = styledField({ AddonsConfig.data.score300Popup }, { AddonsConfig.data.score300Popup = it })
    private val popup270Field = styledField({ AddonsConfig.data.score270Popup }, { AddonsConfig.data.score270Popup = it })
    private val score270Field = messageField({ AddonsConfig.data.score270Message }, { AddonsConfig.data.score270Message = it })
    private val mimicField = messageField({ AddonsConfig.data.mimicMessageText }, { AddonsConfig.data.mimicMessageText = it })
    private val score300Field = messageField({ AddonsConfig.data.score300Message }, { AddonsConfig.data.score300Message = it })
    private val i4TitleField = styledField({ AddonsConfig.data.i4AlertTitle }, { AddonsConfig.data.i4AlertTitle = it })
    private val i4SubtitleField = styledField({ AddonsConfig.data.i4AlertSubtitle }, { AddonsConfig.data.i4AlertSubtitle = it })
    private val sprayField = styledField({ AddonsConfig.data.sprayText }, { AddonsConfig.data.sprayText = it })

    private val leapField = messageField({ AddonsConfig.data.leapMessageText }, { AddonsConfig.data.leapMessageText = it })
    private val roomClearField = styledField({ AddonsConfig.data.roomClearText }, { AddonsConfig.data.roomClearText = it })
    private val thornField = styledField({ AddonsConfig.data.thornBowText }, { AddonsConfig.data.thornBowText = it })
    private val bloodField = styledField({ AddonsConfig.data.bloodText }, { AddonsConfig.data.bloodText = it })

    private val ownNameField: TextField = run {
        lateinit var field: TextField
        field = TextField(
            getText = { AddonsConfig.data.nameText },
            setText = { AddonsConfig.data.nameText = it },
            maxLength = CustomName.MAX_LENGTH,
            acceptChar = { it.code >= 32 && it.code != 127 && it != '§' },
            onSubmit = { field.unfocus() },
            onBlur = { AddonsConfig.save() },
        )
        field
    }

    private var faceShortcut = ""
    private var faceText = ""
    private val faceShortcutField = TextField({ faceShortcut }, { faceShortcut = it }, ChatFaces.MAX_SHORTCUT, { it.code > 32 && it.code != 127 && it != '§' }, { addFace() })
    private val faceTextField = TextField({ faceText }, { faceText = it }, ChatFaces.MAX_TEXT, onSubmit = { addFace() })

    private fun addFace() {
        if (!ChatFaces.add(faceShortcut, faceText)) return
        faceShortcut = ""
        faceText = ""
        AddonsConfig.save()
    }

    /** Message boxes save when you press Enter or click away. */
    private fun messageField(get: () -> String, set: (String) -> Unit): TextField {
        lateinit var field: TextField
        field = TextField(getText = get, setText = set, maxLength = maxMsg, onSubmit = { field.unfocus() }, onBlur = { AddonsConfig.save() })
        return field
    }

    /** Box that edits only the text: the color / bold codes at the start are kept and set with the swatches. */
    private fun styledField(get: () -> String, set: (String) -> Unit): TextField {
        lateinit var field: TextField
        field = TextField(
            getText = { StyledText.parse(get()).text },
            setText = { val p = StyledText.parse(get()); set(StyledText.build(p.color, p.bold, it)) },
            maxLength = maxMsg,
            onSubmit = { field.unfocus() },
            onBlur = { AddonsConfig.save() },
        )
        return field
    }

    private val webhookField: TextField = run {
        lateinit var field: TextField
        field = TextField(
            getText = { AddonsConfig.data.webhookUrl },
            setText = { AddonsConfig.data.webhookUrl = it.trim() },
            maxLength = 200,
            acceptChar = { it.code in 33..126 },
            onSubmit = { field.unfocus() },
            onBlur = { AddonsConfig.save() },
            masked = true,
        )
        field
    }

    private val melodyField = run {
        lateinit var field: TextField
        field = TextField(
            getText = { AddonsConfig.data.melodyText },
            setText = { AddonsConfig.data.melodyText = MelodyMessage.clean(it) },
            maxLength = maxMsg,
            onSubmit = { field.unfocus() },
            onBlur = { AddonsConfig.save() },
        )
        field
    }

    /** The name of one of your own looks of the terminals. */
    private val lookNameField = run {
        lateinit var field: TextField
        field = TextField(
            getText = { TerminalLook.current.name },
            setText = { TerminalLook.rename(it) },
            maxLength = 12,
            onSubmit = { field.unfocus() },
            onBlur = { if (TerminalLook.current.name.isBlank()) TerminalLook.rename(TerminalLook.freeName()); AddonsConfig.save() },
        )
        field
    }

    private val allFields get() = listOf(melodyField, lookNameField, searchField, nameField, reasonField, kickField, greeterField, farewellField, score270Field, score300Field, mimicField, popup300Field, popup270Field, i4TitleField, i4SubtitleField, sprayField, webhookField, leapField, bloodField, thornField, roomClearField, ownNameField, faceShortcutField, faceTextField)

    override fun isPauseScreen() = false

    private val LEAP_PLACES = arrayOf("Top left", "Top right", "Bottom left", "Bottom right", "Free corner")
    private fun leapPlace(i: Int) = cycle(LEAP_PLACES[i],
        if (i < 4) "Class in this corner of the leap menu" else "Your own class isn't in the menu, so this one goes in the corner that is left",
        { AddonsConfig.data.leapCorners[i] }, { LeapMenu.step(i, 1) }, { LeapMenu.step(i, -1) })

    private val INVITE_REQUESTS = arrayOf("Nothing", "Ask me", "Invite")
    private val COMMAND_WHO = arrayOf("Off", "Only you", "Everyone")

    /** One row for each chat command, with who can use it. */
    private fun commandRows(kind: ChatCommands.Kind): List<Item> = ChatCommands.COMMANDS.filter { it.kind == kind }.map { c ->
        cycle(c.label, c.desc, { COMMAND_WHO[ChatCommands.whoCan(c).coerceIn(0, 2)] },
            { ChatCommands.setWho(c, (ChatCommands.whoCan(c) + 1) % 3) },
            { ChatCommands.setWho(c, (ChatCommands.whoCan(c) + 2) % 3) })
    }

    // ───────────────────────── Category contents ─────────────────────────
    private fun items(c: Cat): List<Item> = when (c) {
        Cat.PARTY -> listOf(
            folder("Auto-kick"),
            toggle(tAutoKick), toggle(tPartyFinder), toggle(tAnnounce),
            textRow("Message before the kick", "You can use {name} and {reason}", kickField, "No message, just kick"),
            folder(BLACKLIST_FOLDER, AddonsConfig.data.blacklist.size),
            *(importing?.let(::importRows) ?: (listOf(nameInput(), statusRow()) + sharingRows() + blacklistRows())).toTypedArray(),
            folder("Party Finder"),
            toggle(tFinder), toggle(tFinderStats),
            folder("Player info"),
            toggle(tPlayerInfo), toggle(tInfoFinder),
            cycle("Floor", "The floor whose time and runs you see", { AddonsConfig.data.playerInfoFloor.ifEmpty { "Last played" } }, { nextInfoFloor(1) }, { nextInfoFloor(-1) }),
            sub("In the message"),
            toggle(tInfoGear), toggle(tInfoButtons),
            folder("Greeter"),
            toggle(tGreeter),
            textRow("Greeting", "You can use {name}, {class} and {level}", greeterField, "Nothing is sent"),
            folder("Farewell"),
            toggle(tFarewell),
            textRow("Farewell message", "Sent when the run ends", farewellField, "Nothing is sent"),
            folder("Chat commands"),
            toggle(tChatCmds),
            sub("Where they work"),
            toggle(tCmdParty), toggle(tCmdPrivate), toggle(tCmdGuild), toggle(tCmdCoop),
            slider("Answer delay", "More if Hypixel tells you to slow down. 20 ticks are a second",
                { AddonsConfig.data.chatCommandDelay }, { AddonsConfig.data.chatCommandDelay = it }, 0, 20, 1, " ticks"),
            sub("When you lead the party"),
        ) + commandRows(ChatCommands.Kind.LEADER) + sub("About you") + commandRows(ChatCommands.Kind.INFO) +
            sub("Your runs") + commandRows(ChatCommands.Kind.RUNS) +
            listOf(
            sub("Downtime and invites"),
            toggle(tDowntime), toggle(tDowntimeTell),
            cycle("!inv in private", "When someone sends you !inv in a private message",
                { INVITE_REQUESTS[AddonsConfig.data.chatInviteRequests.coerceIn(0, 2)] },
                { AddonsConfig.data.chatInviteRequests = (AddonsConfig.data.chatInviteRequests + 1) % 3 },
                { AddonsConfig.data.chatInviteRequests = (AddonsConfig.data.chatInviteRequests + 2) % 3 }),
            folder("Chat faces"),
            toggle(tFaces),
            sub("Your own"),
            faceInput(),
            ) + ownFaceRows() + sub("From the mod") + faceToggles.map { toggle(it) } + listOf(
            folder("Requeue"),
            toggle(tRequeue),
            slider("Wait time", "Seconds between the end of the run and the requeue", { AddonsConfig.data.requeueDelay }, { AddonsConfig.data.requeueDelay = it }, 1, AutoRequeue.MAX_SECONDS, 1, " s"),
            sub("When it waits or stops"),
            toggle(tRequeueFull), toggle(tRequeueWait),
            keyRow("Requeue key", "Requeues when you press it, also with the auto requeue off. During the countdown it cancels it", Keybinds.requeue),
        )
        Cat.CLEAR -> listOf(
            folder("Score"),
            sub("HUD"),
            toggle(tScoreHud), toggle(tScoreDetail), toggle(tScoreSpirit), toggle(tScorePaul),
            sub("Popups"),
            toggle(tScoreAlert),
            styledRow("300 popup text", "Text and color of the popup", popup300Field, { AddonsConfig.data.score300Popup }, { AddonsConfig.data.score300Popup = it }, "300"),
            toggle(tScore270),
            styledRow("270 popup text", "Text and color of the popup", popup270Field, { AddonsConfig.data.score270Popup }, { AddonsConfig.data.score270Popup = it }, "270"),
            slider("Popup time", "How long the popup stays", { AddonsConfig.data.scorePopupSeconds }, { AddonsConfig.data.scorePopupSeconds = it }, 1, 10, 1, " s"),
            toggle(tPopupTime),
            sub("Chat messages"),
            toggle(t270Chat), toggle(t300Chat), toggle(t270Party),
            textRow("270 party message", "{time} is the run time", score270Field, "Nothing is sent"),
            toggle(t300Party),
            textRow("300 party message", "{time} is the run time", score300Field, "Nothing is sent"),
            sub("Boss portal"),
            toggle(tScorePortal), toggle(tScorePortalBefore),
            colorRow("Portal color at 300", portalPicker),
            folder("Starred mobs"),
            toggle(tStar),
            sub("Look"),
            cycle("Style", "How starred mobs are highlighted",
                { STAR_STYLES[AddonsConfig.data.starMobsStyle.coerceIn(0, 2)] },
                { AddonsConfig.data.starMobsStyle = (AddonsConfig.data.starMobsStyle + 1) % 3 },
                { AddonsConfig.data.starMobsStyle = (AddonsConfig.data.starMobsStyle + 2) % 3 }),
            *extras(Extras.Place.STARRED),
            slider("Range", "Only shows starred mobs closer than this", { AddonsConfig.data.starMobsRange }, { AddonsConfig.data.starMobsRange = it }, 8, MAX_RANGE, 1, " blocks"),
            cycle("Line", "Draws a line to the nearest one or to all of them",
                { STAR_TRACERS[AddonsConfig.data.starMobsTracer.coerceIn(0, 2)] },
                { AddonsConfig.data.starMobsTracer = (AddonsConfig.data.starMobsTracer + 1) % 3 },
                { AddonsConfig.data.starMobsTracer = (AddonsConfig.data.starMobsTracer + 2) % 3 }),
            slider("Box and line opacity", "Opacity of the box and the line", { AddonsConfig.data.starMobsBoxOpacity }, { AddonsConfig.data.starMobsBoxOpacity = it }, 10, 100, 5, "%"),
            slider("Box and line width", "Thickness of the box and the line", { AddonsConfig.data.starMobsLineWidth }, { AddonsConfig.data.starMobsLineWidth = it }, 1, 5, 1, ""),
            sub("Kinds of mob"),
            toggle(tStarMini), toggle(tStarFel), toggle(tStarInvisible),
            sub("Extras"),
            toggle(tStarFlash), toggle(tStarPulse),
            toggle(tStarHud),
            sub("Colors"),
            colorRow("Starred color", starPicker),
            colorRow("Mini-boss color", starMiniPicker),
            colorRow("Fel color", starFelPicker),
            folder("Room cleared"),
            toggle(tRoomClear), toggle(tRoomClearAll),
            sub("Alert"),
            styledRow("Alert text", "Text of the alert. Move it in Edit HUD", roomClearField, { AddonsConfig.data.roomClearText }, { AddonsConfig.data.roomClearText = it }, "Room cleared"),
            toggle(tRoomClearSecrets),
            slider("Alert time", "How long the alert stays", { AddonsConfig.data.roomClearSeconds }, { AddonsConfig.data.roomClearSeconds = it }, 1, 10, 1, " s"),
            sub("Sound"),
            cycle("Alert sound", "Sound with the alert",
                { if (AddonsConfig.data.roomClearSound <= 0) "Off" else dev.triplea.addons.feature.DungeonQol.CHIME_NAMES[(AddonsConfig.data.roomClearSound - 1).coerceIn(0, 3)] },
                { stepRoomSound(1) }, { stepRoomSound(4) }),
            slider("Alert volume", "Over 100% is louder than the game normally plays", { AddonsConfig.data.roomClearVolume }, {
                if (it != AddonsConfig.data.roomClearVolume && AddonsConfig.data.roomClearSound > 0) dev.triplea.addons.feature.DungeonQol.previewSound(AddonsConfig.data.roomClearSound - 1, it)
                AddonsConfig.data.roomClearVolume = it
            }, 5, 300, 5, "%"),
            button("Test the alert", "Close the menu to see it") { dev.triplea.addons.dungeon.map.RoomClear.test() },
            folder("Bats"),
            toggle(tBats),
            sub("Look"),
            toggle(tBatLine), toggle(tBatHighlight),
            sub("Which ones"),
            *extras(Extras.Place.BATS),
            slider("Range", "Only shows bats closer than this", { AddonsConfig.data.batTracerRange }, { AddonsConfig.data.batTracerRange = it }, MIN_RANGE, MAX_RANGE, 1, " blocks"),
            colorRow("Bat color", batPicker),
            folder("Blessings"),
            toggle(tBless), toggle(tBlessCompact),
            folder("Puzzles"),
            toggle(tPzPuzzles),
            sub("Water Board"),
            toggle(tPzWater), toggle(tPzWaterFast), toggle(tPzWaterSound), toggle(tPzWaterLine),
            sub("Ice"),
            toggle(tPzIceFill), toggle(tPzIcePath),
            sub("Boulder"),
            toggle(tPzBoulder), toggle(tPzBoulderFast), toggle(tPzBoulderNext),
            sub("Blazes"),
            toggle(tPzBlaze),
            slider("Blazes marked", "How many of them you see", { AddonsConfig.data.puzzleBlazeCount }, { AddonsConfig.data.puzzleBlazeCount = it }, 1, 10, 1, ""),
            toggle(tPzBlazeAim),
            sub("Other puzzles"),
            toggle(tPzBeams), toggle(tPzWeirdos), toggle(tPzTtt), toggle(tPzQuiz), toggle(tPzMaze),
            button("Forget saved quiz answers", "Goes back to the list of the mod") { AddonsConfig.data.quizLearned.clear() },
            sub("Look"),
            colorRow("Do now", puzzleNowPicker),
            colorRow("Do next", puzzleNextPicker),
            colorRow("Later", puzzleRestPicker),
            colorRow("Wrong", puzzleWrongPicker),
            slider("Puzzle fill", "How solid the boxes are", { AddonsConfig.data.puzzleOpacity }, { AddonsConfig.data.puzzleOpacity = it }, 0, 100, 5, "%"),
            slider("Puzzle line width", "How thick the lines are", { AddonsConfig.data.puzzleWidth }, { AddonsConfig.data.puzzleWidth = it }, 1, 8, 1, ""),
            slider("Puzzle text size", "0 hides the text", { AddonsConfig.data.puzzleTextSize }, { AddonsConfig.data.puzzleTextSize = it }, 0, 300, 10, "%"),
            toggle(tPzTracer), toggle(tPzThrough),
            sub("After a puzzle"),
            toggle(tPzTimes), toggle(tPzDraft),
            folder("Blood room"),
            toggle(tBloodHelper),
            sub("What you see"),
            toggle(tBloodLane), toggle(tBloodMarkers), toggle(tBloodHeads),
            sub("Alert"),
            toggle(tBloodPopup),
            styledRow("Kill alert text", "Text of the alert", bloodField, { AddonsConfig.data.bloodText }, { AddonsConfig.data.bloodText = it }, "Kill"),
            cycle("Blood sound", "Sound at the moment to hit",
                { BLOOD_SOUNDS[AddonsConfig.data.bloodSound.coerceIn(0, 2)] },
                { AddonsConfig.data.bloodSound = (AddonsConfig.data.bloodSound + 1) % 3 },
                { AddonsConfig.data.bloodSound = (AddonsConfig.data.bloodSound + 2) % 3 }),
            sub("Timing"),
            slider("First four offset", "Moves the moment to kill the first four mobs, if it comes early or late", { AddonsConfig.data.bloodOffsetMs }, { AddonsConfig.data.bloodOffsetMs = it }, -2000, 2000, 50, " ms"),
            sub("Colors"),
            colorRow("Wait color", bloodWaitPicker),
            colorRow("Kill color", bloodKillPicker),
            sub("In chat"),
            toggle(tBloodTimer),
            folder("Auto sprint"),
            toggle(tSprint), toggle(tSprintDungeons), toggle(tSprintNoWater),
            folder("Quality of life"),
            sub("Party"),
            toggle(tTeamHistory),
            sub("Secrets"),
            toggle(tSecretChime), toggle(tSecretTeam),
            cycle("Secret sound", "Which sound plays",
                { dev.triplea.addons.feature.DungeonQol.CHIME_NAMES[AddonsConfig.data.secretChimeSound.coerceIn(0, 3)] },
                { AddonsConfig.data.secretChimeSound = (AddonsConfig.data.secretChimeSound + 1) % 4; dev.triplea.addons.feature.DungeonQol.playChime() },
                { AddonsConfig.data.secretChimeSound = (AddonsConfig.data.secretChimeSound + 3) % 4; dev.triplea.addons.feature.DungeonQol.playChime() }),
            slider("Secret sound volume", "Over 100% is louder than the game normally plays",
                { AddonsConfig.data.secretChimeVolume }, {
                    if (it != AddonsConfig.data.secretChimeVolume) dev.triplea.addons.feature.DungeonQol.previewSound(AddonsConfig.data.secretChimeSound, it)
                    AddonsConfig.data.secretChimeVolume = it
                }, 5, 300, 5, "%"),
        )
        Cat.BOSSES -> listOf(
            *bossExtras(),
            folder("F4 Thorn"),
            toggle(tThorn),
            sub("Thorn and bears"),
            toggle(tThornHud), toggle(tThornOutline), toggle(tThornBears),
            sub("Spirit Bow"),
            toggle(tThornBow), toggle(tThornBowLine), toggle(tThornBowAlert),
            styledRow("Bow alert text", "Text of the alert. Move it in Edit HUD", thornField, { AddonsConfig.data.thornBowText }, { AddonsConfig.data.thornBowText = it }, "Spirit Bow"),
            sub("Other alerts"),
            toggle(tThornLast), toggle(tThornSound),
            sub("Colors"),
            colorRow("Thorn color", thornPicker),
            colorRow("Bear color", bearPicker),
            colorRow("Bow color", bowPicker),
            folder("F5 Livid"),
            toggle(tLivid),
            sub("The real one"),
            toggle(tLividOutline), toggle(tLividLine),
            sub("The others"),
            toggle(tLividHide),
            sub("Health and time"),
            toggle(tLividHealth),
            slider("Livid health size", "Size of the health over his head", { AddonsConfig.data.lividHealthSize }, { AddonsConfig.data.lividHealthSize = it }, 50, 400, 10, "%"),
            toggle(tLividTimer),
            folder("F6 Sadan"),
            toggle(tTerracotta),
            sub("Look"),
            slider("Terracotta timer size", "Size of the time over each terracotta", { AddonsConfig.data.terracottaSize }, { AddonsConfig.data.terracottaSize = it }, 50, 400, 10, "%"),
            colorRow("Timer color", terracottaPicker),
            colorRow("Last 3 seconds", terracottaSoonPicker),
            folder("Boss timers"),
            toggle(tBossTimers),
            sub("Storm"),
            toggle(tTimerPad), toggle(tTimerPillar), toggle(tTimerPillarSound),
            slider("Pillar time", "From Storm's call to the moment of the pillar. 20 ticks are a second", { AddonsConfig.data.timerPillarTicks }, { AddonsConfig.data.timerPillarTicks = it }, 30, 90, 1, " ticks"),
            toggle(tTimerLightning),
            sub("Goldor and Necron"),
            toggle(tTimerTerminals), toggle(tTimerGoldor), toggle(tTimerNecron),
            sub("Look of the timers"),
            cycle("Time in", "How the time is written",
                { if (AddonsConfig.data.timerInTicks) "Ticks" else "Seconds" },
                { AddonsConfig.data.timerInTicks = !AddonsConfig.data.timerInTicks }),
            toggle(tTimerNames), toggle(tTimerBars),
            colorRow("Boss timer color", bossTimerPicker),
            colorRow("Last third", bossTimerSoonPicker),
            folder("F7 Phase 2"),
            toggle(tDiorite),
            folder("F7 Phase 3"),
            toggle(tP3),
            sub("Simon Says"),
            toggle(tSimon), toggle(tSimonNumbers),
            slider("Number size", "Size of the numbers over the buttons", { AddonsConfig.data.simonNumberSize }, { AddonsConfig.data.simonNumberSize = it }, 50, 200, 10, "%"),
            colorRow("Button color", simonPicker),
            slider("Button fill", "How solid the color over the buttons is", { AddonsConfig.data.simonOpacity }, { AddonsConfig.data.simonOpacity = it }, 0, 100, 5, "%"),
            toggle(tSimonSkip), toggle(tSimonBroke),
            sub("I4"),
            toggle(tI4Helper), toggle(tI4Aim), toggle(tI4Next), toggle(tI4Hit), toggle(tI4Count),
            colorRow("I4 color", i4Picker),
            colorRow("Already hit color", i4HitPicker),
            slider("I4 fill", "How solid the color over the blocks is", { AddonsConfig.data.i4Opacity }, { AddonsConfig.data.i4Opacity = it }, 0, 100, 5, "%"),
            toggle(tI4),
            styledRow("I4 popup title", "{name} is the player who finished it", i4TitleField, { AddonsConfig.data.i4AlertTitle }, { AddonsConfig.data.i4AlertTitle = it }, "No title"),
            styledRow("I4 popup subtitle", "Smaller line below. {name} works here too", i4SubtitleField, { AddonsConfig.data.i4AlertSubtitle }, { AddonsConfig.data.i4AlertSubtitle = it }, "No subtitle"),
            button("Test the popup", "Shows the popup with your name") { I4Alert.test() },
            sub("Gate"),
            toggle(tGate),
            colorRow("Gate color", gatePicker),
            slider("Gate fill", "How solid the color over the gate is", { AddonsConfig.data.gateOpacity }, { AddonsConfig.data.gateOpacity = it }, 0, 80, 5, "%"),
        ) + terminalRows() + melodyRows() + listOf(
            folder("King relic"),
            toggle(tRelic),
            sub("When they appear"),
            toggle(tRelicSpawn), toggle(tRelicSound), toggle(tRelicPlaces),
            sub("Your cauldron"),
            toggle(tRelicCauldron), toggle(tRelicLine),
            sub("Times in chat"),
            toggle(tRelicChat), toggle(tRelicTeam),
            folder("Dragon timers"),
            sub("Spawn"),
            toggle(tDragonSpawn), toggle(tSplit), toggle(tWorldTimer),
            slider("Timer size", "Size of the countdown over the statues", { AddonsConfig.data.dragonWorldTimerSize }, { AddonsConfig.data.dragonWorldTimerSize = it }, 50, 400, 10, "%"),
            sub("Ice Spray"),
            toggle(tSprayAlert), toggle(tDragonSound),
            styledRow("Spray message", "Text shown when it's time to spray", sprayField, { AddonsConfig.data.sprayText }, { AddonsConfig.data.sprayText = it }, "Spray"),
            slider("Spray lead", "How long before the spawn you get the message",
                { AddonsConfig.data.sprayLeadTimeMs }, { AddonsConfig.data.sprayLeadTimeMs = it }, 0, 600, 10, " ms"),
            toggle(tSprayPing),
            folder("Dragon debuff"),
            toggle(tIceSpray), toggle(tIceSprayChat),
            folder("Dragon highlight"),
            sub("Marks"),
            toggle(tDragonEsp), toggle(tDragonBoxes), toggle(tDragonTracer),
            sub("Health"),
            toggle(tDragonHealth),
            slider("Health size", "Size of the health over the dragons", { AddonsConfig.data.dragonHealthSize }, { AddonsConfig.data.dragonHealthSize = it }, 50, 600, 10, "%"),
            toggle(tDragonHealthName), toggle(tDragonHideName),
        )
        Cat.ITEMS -> listOf(
            folder("Spirit Leap"),
            toggle(tLeapMenu), toggle(tLeapKeys),
            slider("Leap menu size", "Size of the leap menu", { AddonsConfig.data.leapSize }, { AddonsConfig.data.leapSize = it }, 60, 160, 5, "%"),
            sub("Corners"),
            leapPlace(0), leapPlace(1), leapPlace(2), leapPlace(3), leapPlace(4),
            button("See the menu", "Opens it with a made-up party") { Minecraft.getInstance().gui.setScreen(LeapMenu.Preview(this)) },
            sub("Class colors"),
            *dev.triplea.addons.feature.DungeonMapHud.CLASS_COLORS.keys.map { colorRow("$it color", mapPickers.getValue(it)) }.toTypedArray(),
            sub("Party message"),
            toggle(tLeapMsg),
            textRow("Leap message", "You can use {name} and {class}", leapField, "Nothing is sent"),
            folder("Mask & pet timers"),
            toggle(tMasks),
            sub("When they show"),
            toggle(tMasksDungeon),
            cycle("Show when ready", "Keeps your items on screen when they're off cooldown",
                { maskAlwaysLabel() }, { stepMaskAlways(1) }, { stepMaskAlways(-1) }),
            sub("Look"),
            cycle("Direction", "Layout of the timers",
                { if (AddonsConfig.data.maskTimersVertical) "Vertical" else "Horizontal" },
                { AddonsConfig.data.maskTimersVertical = !AddonsConfig.data.maskTimersVertical },
                { AddonsConfig.data.maskTimersVertical = !AddonsConfig.data.maskTimersVertical }),
            toggle(tMasksNames), toggle(tMasksInvuln),
            sub("Sounds"),
            toggle(tMasksProcSound), toggle(tMasksSound),
            button("Test the timers", "Starts every cooldown so you can place them in Edit HUD") { MaskTimers.test() },
            folder("Etherwarp"),
            toggle(tEther), toggle(tEtherAlways),
            sub("Look"),
            cells("Style", { "How the block is marked" }, listOf("Outline", "Filled", "Both"), 52, { AddonsConfig.data.etherwarpStyle == it }) { AddonsConfig.data.etherwarpStyle = it },
            colorRow("Block color", etherPicker),
            sub("When you can't"),
            toggle(tEtherFail),
            colorRow("Blocked color", etherFailPicker),
            sub("Block"),
            slider("Opacity", "How solid the filled part is", { AddonsConfig.data.etherwarpOpacity }, { AddonsConfig.data.etherwarpOpacity = it }, 5, 100, 5, "%"),
            slider("Outline width", "Thickness of the outline", { AddonsConfig.data.etherwarpWidth }, { AddonsConfig.data.etherwarpWidth = it }, 1, 8, 1, ""),
            toggle(tEtherThrough), toggle(tEtherFull),
            sub("Sound"),
            toggle(tEtherSound),
            cycle("Sound", "Which sound plays",
                { dev.triplea.addons.feature.EtherwarpSound.name() }, { stepEtherSound(1) }, { stepEtherSound(-1) }),
            slider("Volume", "Over 100% is louder than the game normally plays", { AddonsConfig.data.etherwarpSoundVolume }, {
                val moved = it != AddonsConfig.data.etherwarpSoundVolume
                AddonsConfig.data.etherwarpSoundVolume = it
                if (moved) dev.triplea.addons.feature.EtherwarpSound.preview()
            }, 5, 300, 5, "%"),
            slider("Pitch", "Lower or higher sound", { AddonsConfig.data.etherwarpSoundPitch }, {
                val moved = it != AddonsConfig.data.etherwarpSoundPitch
                AddonsConfig.data.etherwarpSoundPitch = it
                if (moved) dev.triplea.addons.feature.EtherwarpSound.preview()
            }, 50, 200, 5, "%"),
            folder("Gyrokinetic Wand"),
            toggle(tGyro), toggle(tGyroCooldown),
            sub("Colors"),
            colorRow("Area color", gyroPicker),
            colorRow("Cooldown color", gyroCooldownPicker),
            sub("Area"),
            toggle(tGyroFloor), toggle(tGyroCenter),
            slider("Ring width", "Thickness of the ring", { AddonsConfig.data.gyroWidth }, { AddonsConfig.data.gyroWidth = it }, 1, 8, 1, ""),
            slider("Ring height", "Glow over the ring, in tenths of a block. 0 = none", { AddonsConfig.data.gyroWall }, { AddonsConfig.data.gyroWall = it }, 0, 40, 1, ""),
            slider("Floor fill", "How much the floor inside is colored. 0 = none", { AddonsConfig.data.gyroFill }, { AddonsConfig.data.gyroFill = it }, 0, 100, 2, "%"),
            toggle(tGyroThrough),
            folder("Spring Boots"),
            toggle(tSpring),
            sub("What you see"),
            toggle(tSpringMark), toggle(tSpringLedge), toggle(tSpringHud),
            sub("Colors"),
            colorRow("Jump color", springPicker),
            colorRow("High enough color", springReachPicker),
            colorRow("Too low color", springBlockedPicker),
            sub("Boxes"),
            slider("Fill", "How solid the boxes are", { AddonsConfig.data.springOpacity }, { AddonsConfig.data.springOpacity = it }, 0, 100, 5, "%"),
            slider("Outline width", "Thickness of the outlines", { AddonsConfig.data.springWidth }, { AddonsConfig.data.springWidth = it }, 1, 8, 1, ""),
            toggle(tSpringThrough),
            folder("Ragnarock"),
            toggle(tRag),
            sub("HUD"),
            toggle(tRagHud), toggle(tRagHeld),
            sub("Messages"),
            toggle(tRagChat), toggle(tRagParty),
            folder("Slot links"),
            toggle(tSlotLinks),
            keyRow("Link key", "Hold it in your inventory and drag from a hotbar slot to another slot. Right click a slot to remove its links", Keybinds.linkSlots),
            sub("Sets"),
            toggle(tLinkByClass),
            cycle("Set", if (AddonsConfig.data.slotLinkByClass) "The set of the class you play" else "You can have five sets of links and change between them",
                { "${SlotLinks.setName()} (${SlotLinks.links().size})" },
                { if (!AddonsConfig.data.slotLinkByClass) AddonsConfig.data.slotLinkSet = AddonsConfig.data.slotLinkSet % 5 + 1 },
                { if (!AddonsConfig.data.slotLinkByClass) AddonsConfig.data.slotLinkSet = (AddonsConfig.data.slotLinkSet + 3) % 5 + 1 }),
            sub("Look"),
            cycle("Show links", "When you see the lines in your inventory",
                { listOf("Under the mouse", "Holding shift", "Always")[AddonsConfig.data.slotLinkShow.coerceIn(0, 2)] },
                { AddonsConfig.data.slotLinkShow = (AddonsConfig.data.slotLinkShow + 1) % 3 }, { AddonsConfig.data.slotLinkShow = (AddonsConfig.data.slotLinkShow + 2) % 3 }),
            toggle(tLinkColors),
            colorRow("Link color", linkPicker),
            slider("Line width", "How thick the lines are", { AddonsConfig.data.slotLinkWidth }, { AddonsConfig.data.slotLinkWidth = it }, 1, 6, 1, ""),
            toggle(tLinkFrames),
            toggle(tLinkSound),
            button("Remove the links of this set", "The other sets stay") { SlotLinks.clear() },
        )
        Cat.LOOT -> listOf(
            folder("Catacombs profit"),
            button("Open details", "All your drops, costs and floors. Also /ta profit") { Minecraft.getInstance().gui.setScreen(ProfitScreen(this)) },
            toggle(tProfit), toggle(tProfitHud),
            sub("HUD"),
            cycle("Period", "What the profit HUD adds up. A session ends after an hour without dungeons",
                { dev.triplea.addons.feature.ProfitTracker.hudPeriod.label },
                { AddonsConfig.data.profitPeriod = (AddonsConfig.data.profitPeriod + 1) % 4 },
                { AddonsConfig.data.profitPeriod = (AddonsConfig.data.profitPeriod + 3) % 4 }),
            slider("Drops shown", "Your most valuable drops, in rows of five", { AddonsConfig.data.profitHudDrops }, { AddonsConfig.data.profitHudDrops = it }, 0, 15, 1, ""),
            toggle(tProfitGraph), toggle(tProfitCosts), toggle(tProfitInRun),
            sub("What it counts"),
            cycle("Time for profit per hour", "Everything also counts the lobby and the Dungeon Hub. It pauses if you go AFK",
                { if (AddonsConfig.data.profitOnlyRunTime) "Only runs" else "Everything" },
                { AddonsConfig.data.profitOnlyRunTime = !AddonsConfig.data.profitOnlyRunTime }),
            toggle(tProfitEssence), toggle(tProfitKismets), toggle(tProfitKeys),
            folder("Croesus & chests"),
            toggle(tCroesusMenu), toggle(tChestMenu), toggle(tChestPanel),
            folder("Chest drops"),
            sub("Prices"),
            cycle("Bazaar price", "Value of your drops, here and in the profit tracker",
                { if (AddonsConfig.data.bazaarSellOffer) "Sell offer" else "Instant sell" },
                { AddonsConfig.data.bazaarSellOffer = !AddonsConfig.data.bazaarSellOffer }),
            sub("Good drops"),
            toggle(tDropWebhook), toggle(tDropChat), toggle(tDropRare),
            slider("Good drop from", "Minimum chest profit",
                { AddonsConfig.data.dropMinProfitM }, { AddonsConfig.data.dropMinProfitM = it }, 5, 500, 5, "M"),
            button("Send a test drop", "Sends a fake Necron's Handle to your webhook") { dev.triplea.addons.feature.ChestDrops.test() },
            folder("Run recap"),
            toggle(tRecap), toggle(tRecapSecrets), toggle(tRecapOpen),
            button("Open the last one", "The map of your last run. Also /ta recap") { dev.triplea.addons.feature.RunRecap.openLast(this) },
            folder("Runs"),
            sub("Saved runs"),
            toggle(tRunHistory),
            slider("Keep last", "Newest runs per floor that cleanup never deletes. Runs with a PB or a best split are always kept",
                { AddonsConfig.data.runCleanKeep }, { AddonsConfig.data.runCleanKeep = it }, 0, 200, 10, " runs"),
            button("Delete old runs", "Deletes the other runs from your computer. Click twice. /ta runs undo puts them back") { dev.triplea.addons.feature.DungeonQol.cleanButton() },
            cycle("Delete automatically", "When the game starts, deletes runs older than this (PBs, best splits and your last runs stay)",
                { AUTO_CLEAN.firstOrNull { it.first == AddonsConfig.data.runAutoCleanDays }?.second ?: "${AddonsConfig.data.runAutoCleanDays} days" },
                { stepAutoClean(1) }, { stepAutoClean(-1) }),
            sub("HUD"),
            toggle(tRunTimer), toggle(tSplits),
            cycle("Compare splits with", "Your PB run or your best time on each split",
                { if (AddonsConfig.data.splitsCompare == 1) "Best segments" else "PB run" },
                { AddonsConfig.data.splitsCompare = 1 - AddonsConfig.data.splitsCompare.coerceIn(0, 1) }),
            sub("In chat"),
            toggle(tSplitsSummary), toggle(tSplitsChat),
            sub("HUD background"),
            toggle(tHudBg),
            slider("Background opacity", "How dark the box behind HUD elements is",
                { AddonsConfig.data.hudBgOpacity }, { AddonsConfig.data.hudBgOpacity = it }, 0, 100, 5, "%"),
            folder("Server lag"),
            toggle(tLagHud),
            slider("Show after", "How long the server has to stop before it tells you", { AddonsConfig.data.lagAfterMs }, { AddonsConfig.data.lagAfterMs = it }, 350, 3000, 50, " ms"),
            toggle(tLagAlways),
            toggle(tLagSummary),
        )
        Cat.MAP -> buildList {
            add(folder("Dungeon map"))
            add(toggle(tMap)); addAll(extras(Extras.Place.MAP))
            add(folder("Look"))
            add(sub("Rooms"))
            add(cycle("Style", "TripleAddons marks room state on the outline. Classic uses checkmarks",
                { MAP_STYLES[AddonsConfig.data.dungeonMapStyle.coerceIn(0, 1)] },
                { AddonsConfig.data.dungeonMapStyle = (AddonsConfig.data.dungeonMapStyle + 1) % 2 }))
            add(cycle("Room text", "What's written on each room",
                { MAP_TEXT[AddonsConfig.data.dungeonMapText.coerceIn(0, 3)] },
                { AddonsConfig.data.dungeonMapText = (AddonsConfig.data.dungeonMapText + 1) % 4 },
                { AddonsConfig.data.dungeonMapText = (AddonsConfig.data.dungeonMapText + 3) % 4 }))
            add(toggle(tMapChecks))
            add(sub("Around the map"))
            add(toggle(tMapInfo)); add(toggle(tMapBorder))
            add(slider("Map background", "Opacity of the box behind the map", { AddonsConfig.data.dungeonMapBg }, { AddonsConfig.data.dungeonMapBg = it }, 0, 100, 5, "%"))
            add(folder("Players"))
            add(toggle(tMapHeads)); add(toggle(tMapRing))
            add(slider("Head size", "Size of the heads on the map", { AddonsConfig.data.dungeonMapHeadSize }, { AddonsConfig.data.dungeonMapHeadSize = it }, 4, 12, 1, ""))
            add(folder("Mimic"))
            add(toggle(tMimicMsg))
            add(textRow("Mimic message", "Keep \"mimic dead\" or \"mimic killed\" in it so your team's mods detect it", mimicField, "Mimic dead!"))
            add(folder("Room colors"))
            add(button("Reset colors", "Restores the default room colors") { AddonsConfig.data.dungeonMapColors.clear(); AddonsConfig.save() })
            for ((key, v) in dev.triplea.addons.feature.DungeonMapHud.COLOR_KEYS) add(colorRow(v.first, mapPickers.getValue(key)))
        }
        Cat.VISUAL -> nameRows() + capeRows() + sizeRows() + shareRows() + reviewRows() + beamRows() + listOf(
            folder("Screen"),
            sub("Fullbright"),
            toggle(tFullbright),
            slider("Fullbright level", "Less than 100% keeps some of the shadows", { AddonsConfig.data.fullbrightLevel }, { AddonsConfig.data.fullbrightLevel = it }, 10, 100, 5, "%"),
            toggle(tFullbrightDungeons),
            keyRow("Fullbright key", "Turns it on and off while you play. Click and press a key, Esc clears it", Keybinds.fullbright),
            sub("Hide"),
            toggle(tFire), toggle(tNoFront),
            folder("Block overlay"),
            toggle(tBlock),
            sub("Look"),
            cells("Style", { "How the block is marked" }, listOf("Outline", "Filled", "Both"), 52, { AddonsConfig.data.blockOverlayStyle == it }) { AddonsConfig.data.blockOverlayStyle = it },
            colorRow("Outline color", blockPicker),
            colorRow("Fill color", blockFillPicker),
            slider("Opacity", "How solid the filled part is", { AddonsConfig.data.blockOverlayOpacity }, { AddonsConfig.data.blockOverlayOpacity = it }, 5, 100, 5, "%"),
            slider("Outline width", "Thickness of the outline", { AddonsConfig.data.blockOverlayWidth }, { AddonsConfig.data.blockOverlayWidth = it }, 1, 8, 1, ""),
            sub("How it works"),
            toggle(tBlockSlide), toggle(tBlockThrough), toggle(tBlockFull), toggle(tBlockDungeons),
            folder("Sky"),
            toggle(tSky), toggle(tAstral),
            sub("In the boss"),
            cycle("Astral sky in F7 boss", "When it shows in the F7 and M7 boss. The rest of the dungeon never has it",
                { listOf("Off", "Phase 2", "All phases")[AddonsConfig.data.astralBoss.coerceIn(0, 2)] },
                { AddonsConfig.data.astralBoss = (AddonsConfig.data.astralBoss + 1) % 3 },
                { AddonsConfig.data.astralBoss = (AddonsConfig.data.astralBoss + 2) % 3 }),
            sub("Astral sky"),
            cycle("Palette", "Colors of the astral sky",
                { AstralSky.paletteName(AddonsConfig.data.astralPalette) },
                { AddonsConfig.data.astralPalette = (AddonsConfig.data.astralPalette + 1) % AstralSky.PALETTE_NAMES.size },
                { val n = AstralSky.PALETTE_NAMES.size; AddonsConfig.data.astralPalette = (AddonsConfig.data.astralPalette + n - 1) % n }),
            slider("Nebula", "Amount of nebula", { AddonsConfig.data.astralNebula }, { AddonsConfig.data.astralNebula = it }, 0, 100, 5, "%"),
            slider("Stars", "Amount of stars", { AddonsConfig.data.astralStars }, { AddonsConfig.data.astralStars = it }, 0, 100, 5, "%"),
            toggle(tTwinkle), toggle(tPlanet),
            folder("Sky picture"),
            cycle("Picture", "Uses your own picture as the sky",
                { skyImageLabel() }, { stepSkyImage(1) }, { stepSkyImage(-1) }, room = 124),
            button("Open sky folder", "Put your PNG or JPG files here") { SkyImages.openFolder() },
            sub("Adjust"),
            cycle("Fit", "Panorama wraps all around you, wallpaper stays above the horizon",
                { SkyImages.FIT_NAMES[AddonsConfig.data.astralImageFit.coerceIn(0, 2)] },
                { AddonsConfig.data.astralImageFit = (AddonsConfig.data.astralImageFit + 1) % 3 },
                { AddonsConfig.data.astralImageFit = (AddonsConfig.data.astralImageFit + 2) % 3 }),
            slider("Brightness", "Brightness of your picture", { AddonsConfig.data.astralImageBright }, { AddonsConfig.data.astralImageBright = it }, 20, 200, 10, "%"),
            slider("Rotation", "Turns the picture around you", { AddonsConfig.data.astralImageRotate }, { AddonsConfig.data.astralImageRotate = it }, 0, 355, 5, "°"),
            toggle(tImageStars),
        )
        Cat.SETTINGS -> listOf(
            folder("Interface"),
            sub("Colors"),
            slider("Menu transparency", "How see-through the menu is",
                { 100 - AddonsConfig.data.guiOpacity }, { AddonsConfig.data.guiOpacity = 100 - it }, 0, 90, 5, "%"),
            presetRow(),
            colorRow("Custom accent", uiPicker),
            slider("Accent tint", "How much of the accent color tints the menu",
                { AddonsConfig.data.guiTint }, { AddonsConfig.data.guiTint = it }, 0, 40, 2, "%"),
            sub("Size and text"),
            cycle("GUI size", "Size of the menu. Game follows your GUI scale",
                { if (AddonsConfig.data.guiSize <= 0) "Game" else "${AddonsConfig.data.guiSize}x" },
                { AddonsConfig.data.guiSize = (AddonsConfig.data.guiSize + 1) % 5 },
                { AddonsConfig.data.guiSize = (AddonsConfig.data.guiSize + 4) % 5 }),
            toggle(tShadow),
            sub("Animations"),
            toggle(tAnims),
            slider("Animation speed", "Speed of the menu animations", { AddonsConfig.data.guiAnimSpeed }, { AddonsConfig.data.guiAnimSpeed = it }, 50, 200, 10, "%"),
            sub("Layout"),
            toggle(tDetail),
            cycle("Tab style", "How the selected tab is marked",
                { if (AddonsConfig.data.guiTabStyle == 1) "Block" else "Underline" },
                { AddonsConfig.data.guiTabStyle = 1 - AddonsConfig.data.guiTabStyle.coerceIn(0, 1) }),
            button("Reset interface", "Restores the default look and position of the menu") {
                val d = AddonsConfig.data
                d.uiColor = AddonsConfig.DEFAULT_UI_COLOR; d.guiOpacity = 95; d.guiTint = 6; d.guiSize = 0; d.guiTextShadow = false
                d.guiOffX = 0; d.guiOffY = 0
                d.guiAnimations = true; d.guiAnimSpeed = 100; d.guiDetailPanel = true; d.guiTabStyle = 0
            },
            folder("Keybinds"),
            keyRow("Open this menu", "Click and press a key. Esc clears it", Keybinds.menu),
            keyRow("Open HUD editor", "Click and press a key. Esc clears it", Keybinds.hudEditor),
            folder("HUD"),
            toggle(tHudBg), toggle(tHudSidebar),
            slider("Background opacity", "How dark the box behind HUD elements is",
                { AddonsConfig.data.hudBgOpacity }, { AddonsConfig.data.hudBgOpacity = it }, 0, 100, 5, "%"),
            folder("Discord webhook"),
            toggle(tWebhook),
            webhookRow(),
            button("Send a test message", "Posts a test message to your webhook") { Webhook.sendTest() },
        )
    }

    // ───────────────────────── Features ─────────────────────────
    /** One entry of the list on the left, with its options. [id] is "BOSSES/Terminals". */
    private class Feature(val id: String, val name: String, val count: Int, val rows: List<Item>)

    private class Row(val id: String, val item: Item)

    /** A row placed on the screen. */
    private class Placed(val id: String, val item: Item, val y: Int)

    /** Cuts the flat list of a tab at each [folder]. */
    private fun features(c: Cat): List<Feature> {
        val list = items(c)
        val starts = list.indices.filter { list[it].feature }
        return starts.mapIndexed { n, at ->
            Feature("${c.name}/${list[at].label}", list[at].label, list[at].count, list.subList(at + 1, starts.getOrElse(n + 1) { list.size }))
        }
    }

    /** The feature of this tab you are in: the last one you chose, or the first. */
    private fun opened(): String = "${cat.name}/" + (AddonsConfig.data.guiFeatures[cat.name] ?: FIRST.getValue(cat))

    private fun current(list: List<Feature>): Feature = list.firstOrNull { it.id == opened() } ?: list.first()

    /** The options of the feature you are in or, when something is typed in the search box, the matching ones of every tab. */
    private fun shownRows(): List<Row> {
        val query = MenuSearch.words(searchText)
        if (query.isEmpty()) {
            val f = current(features(cat))
            val rows = f.rows.mapIndexed { i, item -> Row("${f.id}#$i", item) }
            return if (swapped) listOf(Row("back", backRow())) + rows else rows
        }
        val found = ArrayList<Pair<Int, List<Row>>>()
        for (c in Cat.entries) for (f in features(c)) {
            var place = "${c.label} ${f.name}"
            var best = 0
            val rows = ArrayList<Row>()
            f.rows.forEachIndexed { i, item ->
                if (item.heading.isNotEmpty()) place = "${c.label} ${f.name} ${item.heading}"
                if (!item.searchable) return@forEachIndexed
                val score = MenuSearch.score(query, item.label, place, item.desc)
                if (score > 0) { rows.add(Row("${f.id}#$i", item)); best = max(best, score) }
            }
            if (rows.isNotEmpty()) found.add(best to listOf(Row("found/${f.id}", group("${c.label} / ${f.name}"))) + rows)
        }
        if (found.isEmpty()) return listOf(Row("found", Item(20, draw = { ctx, x, y, _ -> ctx.text(fnt, "Nothing matches \"${searchText.trim()}\"", x + 6, y + 6, C.MUTED, sh) })))
        return found.sortedByDescending { it.first }.flatMap { it.second }
    }

    /** Position of every row. Both drawing and clicking use it. */
    private fun place(rows: List<Row>): List<Placed> {
        var y = viewTop + 2 - scroll
        return rows.map { r -> Placed(r.id, r.item, y).also { y += r.item.h } }
    }

    private fun folder(title: String, count: Int = 0) = Item(h = 0, label = title, searchable = false, feature = true, count = count, draw = { _, _, _, _ -> })

    /** Name of a group of options inside a feature. */
    private fun sub(title: String) = Item(h = 24, heading = title, draw = { ctx, x, y, w ->
        ctx.fill(x, y + 6, x + w, y + 21, C.FOLDER)
        ctx.text(fnt, title, x + 6, y + 10, C.ACCENT, sh)
    })

    /** Narrow menu: you asked for the list again in a feature with a preview. */
    private var listBack = false
    private var listRows: List<Pair<String, IntArray>> = emptyList()

    /** Back to the list, in a narrow menu. */
    private fun backRow() = Item(h = 20, label = "< ${cat.label}", desc = "Shows the list again", searchable = false,
        draw = { ctx, x, y, _ -> ctx.text(fnt, "< ${cat.label}", x + 6, y + 6, C.ACCENT, sh) },
        click = { _, _, _, _, _, _ -> listBack = true; scroll = 0; true })

    /** The features of the tab, with how many switches each one has on. */
    private fun drawList(ctx: GuiGraphicsExtractor, mx: Int, my: Int) {
        val list = features(cat)
        val now = current(list)
        val x = px + 10
        val h = ((viewH - 4) / list.size).coerceIn(11, 18)
        ctx.fill(x, viewTop, x + listW, viewBottom, C.SIDE)
        ctx.fill(x + listW - 1, viewTop, x + listW, viewBottom, C.LINE)
        // The mark slides to the feature you choose; between tabs it just appears there
        val at = list.indexOf(now)
        val key = "list:${cat.name}"
        val markY = viewTop + 2 + (ease(key, at.toFloat(), 20f) * h).roundToInt()
        ctx.fill(x, markY, x + listW - 1, markY + h, C.SELECTED)
        listRows = list.mapIndexed { i, f ->
            val y = viewTop + 2 + i * h
            val over = inside(mx, my, x, y, listW - 1, h)
            val hv = ease("list:${f.id}", if (over && f !== now) 1f else 0f, 22f)
            if (hv > 0.01f) ctx.fill(x, y, x + listW - 1, y + h, alpha(C.HOVER_ROW, hv))
            val switches = f.rows.mapNotNull { it.isOn }
            val on = switches.count { it() }
            val shown = if (switches.isEmpty()) f.count else on
            val count = if (shown > 0) "$shown" else ""
            val ty = y + (h - 8) / 2
            val color = if (f === now) C.WHITE else if (over || switches.isEmpty() || on > 0) C.TEXT else C.MUTED
            ctx.text(fnt, fit(f.name, listW - 18 - fnt.width(count)), x + 6, ty, color, sh)
            if (count.isNotEmpty()) ctx.text(fnt, count, x + listW - 7 - fnt.width(count), ty, if (f === now) C.TEXT else C.MUTED, sh)
            if (over) {
                hoverLabel = f.name
                val n = f.rows.count { it.searchable }
                hoverDesc = (if (n == 1) "1 option" else "$n options") + when { switches.isEmpty() -> ""; on == 0 -> ", all off"; else -> ", $on on" }
            }
            f.name to intArrayOf(x, y, listW - 1, h)
        }
    }

    private fun clickList(mx: Int, my: Int): Boolean {
        if (listW == 0) return false
        openFeature(listRows.firstOrNull { (_, r) -> inside(mx, my, r[0], r[1], r[2], r[3]) }?.first ?: return false)
        return true
    }

    private fun openFeature(name: String) {
        listBack = false
        if ("${cat.name}/$name" == opened()) return
        AddonsConfig.data.guiFeatures[cat.name] = name
        AddonsConfig.save()
        startOver()
    }

    /** The feature above or below in the list. */
    private fun stepFeature(step: Int) {
        val list = features(cat)
        val back = listBack
        openFeature(list[Math.floorMod(list.indexOf(current(list)) + step, list.size)].name)
        listBack = back
    }

    private fun openTab(c: Cat) {
        if (c == cat && searchText.isEmpty()) return
        cat = c
        searchText = ""
        listBack = false
        AddonsConfig.data.guiLastCategory = c.name
        startOver()
    }

    /** Other options on the screen: from the top and with nothing half done. */
    private fun startOver() {
        allFields.forEach { it.unfocus() }
        scroll = 0
        turned = 0f
        openPicker = null
        dragPicker = null
        dragSlider = null
        tabSwitchedAt = System.nanoTime()
    }

    // ───────────────────────── Rows ─────────────────────────
    private fun rowHover(x: Int, y: Int, w: Int, h: Int) = inside(curMx, curMy, x, y, w, h) && curMy in viewTop until viewBottom

    private fun group(title: String, right: String = "") = Item(
        h = 22,
        draw = { ctx, x, y, w ->
            val t = title.uppercase()
            spaced(ctx, t, x + 4, y + 10, C.MUTED)
            val tx = x + 4 + spacedWidth(t) + 8
            val rx = if (right.isEmpty()) x + w - 4 else x + w - fnt.width(right) - 10
            ctx.fill(tx, y + 14, rx, y + 15, C.LINE)
            if (right.isNotEmpty()) ctx.text(fnt, right, x + w - 4 - fnt.width(right), y + 10, C.MUTED, sh)
        },
    )

    /** The options that only the cheater version has. */
    private fun extras(place: Extras.Place): Array<Item> =
        Edition.options(place).map { toggle(Toggle(it.id, it.label, it.desc, it.read, it.write)) }.toTypedArray()

    private fun bossExtras(): Array<Item> =
        extras(Extras.Place.BOSSES).let { if (it.isEmpty()) it else arrayOf(folder("All bosses"), *it) }

    private fun toggle(t: Toggle) = Item(
        h = 20, label = t.label, desc = t.desc, isOn = t.read,
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 20)) hoverDesc = t.desc
            val on = t.read()
            ctx.text(fnt, t.label, x + 6, y + 6, if (on) C.TEXT else C.MUTED, sh)
            // OFF | ON, the filled half slides to the chosen side
            val cell = 22
            val bx = x + w - 6 - cell * 2
            val by = y + 4
            ctx.fill(bx, by, bx + cell * 2, by + 12, C.LINE)
            ctx.fill(bx + 1, by + 1, bx + cell * 2 - 1, by + 11, C.BOX)
            val p = ease("t:${t.id}", if (on) 1f else 0f, 20f)
            val fx = bx + 1 + (p * (cell - 1)).roundToInt()
            ctx.fill(fx, by + 1, fx + cell - 1, by + 11, if (on) C.ACCENT else C.OFF)
            val offC = if (!on) C.TEXT else C.FAINT
            val onC = if (on) C.ON_TEXT else C.FAINT
            ctx.text(fnt, "OFF", bx + (cell - fnt.width("OFF")) / 2, by + 2, offC, false)
            ctx.text(fnt, "ON", bx + cell + (cell - fnt.width("ON")) / 2, by + 2, onC, false)
        },
        click = { mx, my, x, y, w, _ ->
            if (inside(mx, my, x, y, w, 20)) { t.write(!t.read()); AddonsConfig.save(); true } else false
        },
    )

    private fun stepEtherSound(by: Int) {
        val n = dev.triplea.addons.feature.EtherwarpSound.COUNT
        AddonsConfig.data.etherwarpSoundType = (AddonsConfig.data.etherwarpSoundType + by + n) % n
        dev.triplea.addons.feature.EtherwarpSound.play()
    }

    private fun stepRoomSound(by: Int) {
        val d = AddonsConfig.data
        d.roomClearSound = (d.roomClearSound.coerceIn(0, 4) + by) % 5
        if (d.roomClearSound > 0) dev.triplea.addons.feature.DungeonQol.playSound(d.roomClearSound - 1, d.roomClearVolume)
    }

    /**
     * "Label      <  value  >": left click = next, right click or the left arrow = previous. The arrows stay in the
     * same place whatever the value is, so you can keep clicking without moving the mouse.
     */
    private fun cycle(label: String, desc: String, value: () -> String, next: () -> Unit, prev: () -> Unit = next, room: Int = 84) = Item(
        h = 20, label = label, desc = desc,
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 20)) hoverDesc = desc
            ctx.text(fnt, label, x + 6, y + 6, C.TEXT, sh)
            val space = cycleRoom(label, w, room)
            val v = ProfitArt.fit(value(), space)
            val right = x + w - 6 - fnt.width(">")
            val left = right - 6 - space
            ctx.text(fnt, ">", right, y + 6, C.MUTED, sh)
            ctx.text(fnt, v, left + (space - fnt.width(v)) / 2, y + 6, C.ACCENT, sh)
            ctx.text(fnt, "<", left - 6 - fnt.width("<"), y + 6, C.MUTED, sh)
        },
        click = { mx, my, x, y, w, button ->
            if (!inside(mx, my, x, y, w, 20)) false else {
                val left = x + w - 6 - fnt.width(">") - 6 - cycleRoom(label, w, room)
                if (button == InputCompat.MOUSE_BUTTON_RIGHT || mx >= left - 18 && mx < left) prev() else next()
                AddonsConfig.save()
                true
            }
        },
    )

    /** Room for the value between the arrows: less if the label is long. */
    private fun cycleRoom(label: String, w: Int, room: Int) = min(room, w - fnt.width(label) - 42).coerceAtLeast(30)

    private fun slider(label: String, desc: String, get: () -> Int, set: (Int) -> Unit, lo: Int, hi: Int, step: Int, unit: String) = Item(
        h = 20, label = label, desc = desc,
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 20)) hoverDesc = desc
            ctx.text(fnt, label, x + 6, y + 6, C.TEXT, sh)
            val tw = 110
            val tx = x + w - 6 - tw
            val v = get().coerceIn(lo, hi)
            val vs = "$v$unit"
            ctx.text(fnt, vs, tx - 8 - fnt.width(vs), y + 6, C.MUTED, sh)
            val frac = (v - lo).toFloat() / (hi - lo)
            val kx = tx + (tw * frac).roundToInt()
            ctx.fill(tx, y + 9, tx + tw, y + 11, C.LINE)
            ctx.fill(tx, y + 9, kx, y + 11, C.ACCENT)
            ctx.fill(kx - 2, y + 5, kx + 2, y + 15, C.WHITE)
        },
        click = { mx, my, x, y, w, _ ->
            val tw = 110
            val tx = x + w - 6 - tw
            if (inside(mx, my, tx - 4, y, tw + 8, 20)) {
                dragTrack = intArrayOf(tx, tw)
                dragSlider = { m ->
                    val t = ((m - dragTrack[0]).toFloat() / dragTrack[1]).coerceIn(0f, 1f)
                    val raw = lo + t * (hi - lo)
                    set(((raw / step).roundToInt() * step).coerceIn(lo, hi))
                }
                dragSlider?.invoke(mx)
                true
            } else false
        },
    )

    private fun button(label: String, desc: String, action: () -> Unit) = Item(
        h = 20, label = label, desc = desc,
        draw = { ctx, x, y, w ->
            val hover = rowHover(x, y, w, 20)
            if (hover) hoverDesc = desc
            ctx.text(fnt, label, x + 6, y + 6, if (hover) C.ACCENT else C.TEXT, sh)
            ctx.text(fnt, ">", x + w - 6 - fnt.width(">"), y + 6, C.MUTED, sh)
        },
        click = { mx, my, x, y, w, _ -> if (inside(mx, my, x, y, w, 20)) { action(); AddonsConfig.save(); true } else false },
    )

    private fun drawBox(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, focused: Boolean) {
        ctx.fill(x, y, x + w, y + h, if (focused) C.ACCENT else C.LINE)
        ctx.fill(x + 1, y + 1, x + w - 1, y + h - 1, C.BOX)
    }

    private fun textRow(label: String, desc: String, field: TextField, placeholder: String) = Item(
        h = 36, label = label, desc = desc,
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 36)) hoverDesc = desc
            ctx.text(fnt, label, x + 6, y + 3, C.MUTED, sh)
            drawBox(ctx, x + 2, y + 13, w - 4, 20, field.focused)
            field.draw(ctx, x + 2, y + 13, w - 4, 20, curMx, C.TEXT, placeholder)
            drawnFields.add(field)
        },
    )

    /** Text box + 16 color swatches + bold, and a preview of how it will look. */
    /** Distance between the color swatches of a text row: they get closer inside folders so the B still fits. */
    private fun swatchStep(w: Int) = ((w - 22) / StyledText.COLORS.size).coerceIn(9, 13)

    private fun styledRow(label: String, desc: String, field: TextField, get: () -> String, set: (String) -> Unit, placeholder: String) = Item(
        h = 50, label = label, desc = desc,
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 50)) hoverDesc = desc
            val parts = StyledText.parse(get())
            ctx.text(fnt, label, x + 6, y + 3, C.MUTED, sh)
            val preview = StyledText.render(get().replace("{name}", Minecraft.getInstance().user.name, true))
            if (StyledText.parse(get()).text.isNotEmpty()) {
                val pw0 = fnt.width(preview)
                ctx.text(fnt, preview, x + w - 4 - pw0, y + 3, C.WHITE, sh)
            }
            drawBox(ctx, x + 2, y + 13, w - 4, 20, field.focused)
            val textColor = parts.color?.let { c -> StyledText.COLORS.firstOrNull { it.first == c }?.second }?.let { ColorUtil.opaque(it) } ?: C.TEXT
            field.draw(ctx, x + 2, y + 13, w - 4, 20, curMx, textColor, placeholder)
            drawnFields.add(field)

            // swatches
            var sx = x + 4
            val sy = y + 37
            val step = swatchStep(w)
            val size = min(9, step - 3)
            for ((code, rgb) in StyledText.COLORS) {
                val selected = parts.color == code
                ctx.fill(sx - 1, sy - 1, sx + size + 1, sy + 10, if (selected) C.WHITE else C.LINE)
                ctx.fill(sx, sy, sx + size, sy + 9, ColorUtil.opaque(rgb))
                sx += step
            }
            val bx = sx + 4
            ctx.fill(bx - 1, sy - 1, bx + 12, sy + 10, if (parts.bold) C.ACCENT else C.LINE)
            ctx.fill(bx, sy, bx + 11, sy + 9, C.BOX)
            ctx.text(fnt, "§lB", bx + 3, sy + 1, if (parts.bold) C.WHITE else C.MUTED, sh)
        },
        click = { mx, my, x, y, w, _ ->
            val sy = y + 37
            val step = swatchStep(w)
            var hit = false
            if (my in sy - 1..sy + 10) {
                val p = StyledText.parse(get())
                var sx = x + 4
                for ((code, _) in StyledText.COLORS) {
                    if (mx in sx - 1 until sx - 1 + step) {
                        set(StyledText.build(if (p.color == code) null else code, p.bold, p.text)); hit = true
                    }
                    sx += step
                }
                val bx = sx + 4
                if (mx in bx - 1..bx + 12) { set(StyledText.build(p.color, !p.bold, p.text)); hit = true }
                if (hit) AddonsConfig.save()
            }
            hit
        },
    )

    /** Key mapping waiting for a key press (after clicking its row). */
    private var listening: KeyMapping? = null

    private fun keyRow(label: String, desc: String, mapping: KeyMapping) = Item(
        h = 20, label = label, desc = desc,
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 20)) hoverDesc = desc
            ctx.text(fnt, label, x + 6, y + 6, C.TEXT, sh)
            val v = if (listening === mapping) "Press a key…" else Keybinds.keyName(mapping)
            val bw = max(60, fnt.width(v) + 12)
            val bx = x + w - 6 - bw
            drawBox(ctx, bx, y + 2, bw, 16, listening === mapping)
            ctx.text(fnt, v, bx + (bw - fnt.width(v)) / 2, y + 6, if (listening === mapping) C.ACCENT else C.TEXT, sh)
        },
        click = { mx, my, x, y, w, _ -> if (inside(mx, my, x, y, w, 20)) { listening = mapping; true } else false },
    )

    /** Quick accent colors. */
    private val presets = listOf(0x3FB8AF, 0x5AA9E6, 0xFF4655, 0x7ED957, 0xF2C14E, 0xF08A4B, 0xC264FE, 0xD9D9E0)

    private fun presetRow() = Item(
        h = 22, label = "Accent presets", desc = "Pick a color, or make your own below",
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 22)) hoverDesc = "Pick a color, or make your own below"
            ctx.text(fnt, "Accent color", x + 6, y + 7, C.TEXT, sh)
            var sx = x + w - 6 - presets.size * 16 + 4
            for (c in presets) {
                val selected = (AddonsConfig.data.uiColor and 0xFFFFFF) == c
                ctx.fill(sx - 1, y + 4, sx + 13, y + 18, if (selected) C.WHITE else C.LINE)
                ctx.fill(sx, y + 5, sx + 12, y + 17, ColorUtil.opaque(c))
                sx += 16
            }
        },
        click = { mx, my, x, y, w, _ ->
            var sx = x + w - 6 - presets.size * 16 + 4
            var hit = false
            for (c in presets) {
                if (inside(mx, my, sx - 1, y + 4, 14, 14)) { AddonsConfig.data.uiColor = c; AddonsConfig.save(); hit = true }
                sx += 16
            }
            hit
        },
    )

    private fun webhookRow() = Item(
        h = 48, label = "Webhook URL", desc = "Discord > channel settings > Integrations > Webhooks",
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 48)) hoverDesc = "Discord > channel settings > Integrations > Webhooks"
            ctx.text(fnt, "Webhook URL", x + 6, y + 3, C.MUTED, sh)
            drawBox(ctx, x + 2, y + 13, w - 4, 20, webhookField.focused)
            webhookField.draw(ctx, x + 2, y + 13, w - 4, 20, curMx, C.TEXT, "https://discord.com/api/webhooks/…")
            drawnFields.add(webhookField)
            val url = AddonsConfig.data.webhookUrl
            if (url.isNotEmpty()) {
                val ok = Webhook.isValidUrl(url)
                ctx.text(fnt, if (ok) "Valid webhook" else "Not a Discord webhook URL", x + 6, y + 37, if (ok) C.OK else C.DANGER, sh)
            }
        },
    )

    private fun nameInput() = Item(
        h = 26, label = "Add player", desc = "The reason is optional",
        draw = { ctx, x, y, w ->
            val bw = 44
            val nw = 110
            drawBox(ctx, x + 2, y + 2, nw, 20, nameField.focused)
            nameField.draw(ctx, x + 2, y + 2, nw, 20, curMx, C.TEXT, "Player name")
            drawnFields.add(nameField)
            val rx = x + 2 + nw + 6
            val rw = w - bw - 8 - nw - 6
            drawBox(ctx, rx, y + 2, rw, 20, reasonField.focused)
            reasonField.draw(ctx, rx, y + 2, rw, 20, curMx, C.TEXT, "Reason (optional)")
            drawnFields.add(reasonField)
            val bx = x + w - bw - 2
            val can = nameText.isNotEmpty()
            val hover = can && rowHover(bx, y + 2, bw, 20)
            ctx.fill(bx, y + 2, bx + bw, y + 22, if (!can) C.LINE else if (hover) ColorUtil.opaque(AddonsConfig.data.uiColor) else AddonsConfig.accentDark)
            ctx.text(fnt, "Add", bx + (bw - fnt.width("Add")) / 2, y + 8, if (can) C.ON_TEXT else C.MUTED, sh)
        },
        click = { mx, my, x, y, w, _ -> if (inside(mx, my, x + w - 46, y + 2, 44, 20)) { submit(); true } else false },
    )

    private fun faceInput() = Item(
        h = 26, label = "Add a face", desc = "What you write and the face it becomes. You can paste it with Ctrl+V",
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 26)) hoverDesc = "What you write and the face it becomes. You can paste it with Ctrl+V"
            val bw = 44
            val sw = 84
            drawBox(ctx, x + 2, y + 2, sw, 20, faceShortcutField.focused)
            faceShortcutField.draw(ctx, x + 2, y + 2, sw, 20, curMx, C.TEXT, ":hi:")
            drawnFields.add(faceShortcutField)
            val fx = x + 2 + sw + 6
            val fw = w - bw - 8 - sw - 6
            drawBox(ctx, fx, y + 2, fw, 20, faceTextField.focused)
            faceTextField.draw(ctx, fx, y + 2, fw, 20, curMx, C.TEXT, "Face")
            drawnFields.add(faceTextField)
            val bx = x + w - bw - 2
            val can = faceShortcut.isNotBlank() && !faceShortcut.startsWith("/") && faceText.isNotBlank()
            val hover = can && rowHover(bx, y + 2, bw, 20)
            ctx.fill(bx, y + 2, bx + bw, y + 22, if (!can) C.LINE else if (hover) ColorUtil.opaque(AddonsConfig.data.uiColor) else AddonsConfig.accentDark)
            ctx.text(fnt, "Add", bx + (bw - fnt.width("Add")) / 2, y + 8, if (can) C.ON_TEXT else C.MUTED, sh)
        },
        click = { mx, my, x, y, w, _ -> if (inside(mx, my, x + w - 46, y + 2, 44, 20)) { addFace(); true } else false },
    )

    private fun ownFaceRows(): List<Item> = AddonsConfig.data.chatFacesOwn.map { (shortcut, text) ->
        Item(
            h = 20, label = "$shortcut   $text",
            draw = { ctx, x, y, w ->
                ctx.text(fnt, fit("$shortcut   $text", w - 30), x + 6, y + 6, C.TEXT, sh)
                val xx = x + w - 14
                ctx.text(fnt, "×", xx, y + 6, if (inside(curMx, curMy, xx - 3, y, 14, 20)) C.DANGER else C.FAINT, sh)
            },
            click = { mx, my, x, y, w, _ ->
                if (inside(mx, my, x + w - 17, y, 14, 20)) {
                    AddonsConfig.data.chatFacesOwn.remove(shortcut)
                    AddonsConfig.save()
                    true
                } else false
            },
        )
    }

    private fun statusRow() = Item(
        h = 14,
        draw = { ctx, x, y, _ ->
            if (status.isNotEmpty() && System.currentTimeMillis() < statusUntil) ctx.text(fnt, status, x + 6, y + 2, statusColor, sh)
        },
    )

    // ── Passing the blacklist to somebody and adding theirs
    /** The list being added, while you look at it. */
    private var importing: BlacklistText.Found? = null
    /** What the last import added, to undo it. */
    private var imported: List<AddonsConfig.Entry> = emptyList()

    private fun sharingRows(): List<Item> = buildList {
        add(button("Import a list", "Copy the list somebody sent you and click here. You see who is in it before adding anybody") { readClipboard() })
        add(button("Copy my list", "Copies everybody in your blacklist, with the reasons, to paste it to somebody") { copyBlacklist() })
        if (imported.isNotEmpty()) add(button("Undo the import", "Takes out the ${players(imported.size)} you have just added") {
            setStatus("${players(AddonsConfig.undoAddAll(imported))} taken out", C.OK)
            imported = emptyList()
        })
        add(sub("Players"))
    }

    private fun players(n: Int) = if (n == 1) "1 player" else "$n players"

    private fun copyBlacklist() {
        val list = AddonsConfig.data.blacklist
        if (list.isEmpty()) return setStatus("Your list is empty", C.DANGER)
        Minecraft.getInstance().keyboardHandler.clipboard = BlacklistText.write(list)
        setStatus("${players(list.size)} copied, paste it to somebody", C.OK)
    }

    private fun readClipboard() {
        val mc = Minecraft.getInstance()
        val found = BlacklistText.compare(mc.keyboardHandler.clipboard.orEmpty(), AddonsConfig.data.blacklist, mc.user.name)
        when {
            found.new.isNotEmpty() -> { importing = found; scroll = 0 }
            found.known > 0 -> setStatus("You already have everybody in that list", C.OK)
            else -> setStatus("There is no list in what you copied", C.DANGER)
        }
    }

    /** The players of the list you are about to add, instead of yours. */
    private fun importRows(found: BlacklistText.Found): List<Item> = buildList {
        add(button("Add ${players(found.new.size)}", if (found.known > 0) "Yours stay as they are. You already have ${found.known} of this list" else "Yours stay as they are") {
            imported = AddonsConfig.addAll(found.new)
            importing = null
            scroll = 0
            setStatus("${players(imported.size)} added", C.OK)
        })
        add(button("Cancel", "Nobody is added") { importing = null; scroll = 0 })
        add(sub(if (found.known > 0) "New players (${found.known} already in your list)" else "New players"))
        for (entry in found.new) add(playerRow(entry) {
            val rest = found.new.filter { it !== entry }
            importing = if (rest.isEmpty()) null else BlacklistText.Found(rest, found.known)
        })
    }

    private fun blacklistRows(): List<Item> {
        val list = AddonsConfig.data.blacklist
        if (list.isEmpty()) return listOf(Item(20, draw = { ctx, x, y, _ -> ctx.text(fnt, "Nobody yet", x + 6, y + 6, C.MUTED, sh) }))
        return list.map { entry ->
            playerRow(entry) {
                AddonsConfig.remove(entry.name)
                setStatus("${entry.name} removed", C.OK)
            }
        }
    }

    /** A player with the reason, and an × that calls [remove]. */
    private fun playerRow(entry: AddonsConfig.Entry, remove: () -> Unit) = Item(
        h = 26, label = entry.name, desc = entry.reason.ifBlank { "No reason given" }, searchable = false,
        draw = { ctx, x, y, w ->
            ctx.text(fnt, entry.name, x + 6, y + 4, C.TEXT, sh)
            val reason = entry.reason.ifBlank { "no reason" }
            ctx.text(fnt, fit(reason, w - 90), x + 6, y + 15, if (entry.reason.isBlank()) C.FAINT else C.MUTED, sh)
            if (entry.addedAt > 0) {
                val ago = ago(entry.addedAt)
                ctx.text(fnt, ago, x + w - 22 - fnt.width(ago), y + 9, C.FAINT, sh)
            }
            val xx = x + w - 14
            val xh = inside(curMx, curMy, xx - 3, y, 14, 26)
            ctx.text(fnt, "×", xx, y + 9, if (xh) C.DANGER else C.FAINT, sh)
        },
        click = { mx, my, x, y, w, _ ->
            if (inside(mx, my, x + w - 17, y, 14, 26)) { remove(); true } else false
        },
    )

    private fun ago(t: Long): String {
        val m = (System.currentTimeMillis() - t) / 60000
        return when {
            m < 1 -> "now"
            m < 60 -> "${m}m ago"
            m < 60 * 24 -> "${m / 60}h ago"
            else -> "${m / (60 * 24)}d ago"
        }
    }

    /** HSV is kept here so dragging stays smooth even on grays / black. */
    private inner class Picker(val get: () -> Int, val set: (Int) -> Unit) {
        var h = 0f; var s = 1f; var v = 1f
        var synced = false
        var svX = 0; var svY = 0; var svW = 1; var svH = 1
        var hueX = 0; var hueY = 0; var hueW = 1; var hueH = 1

        fun sync() {
            val current = get() and 0xFFFFFF
            if (!synced || ColorUtil.hsvToRgb(h, s, v) != current) {
                val hsv = ColorUtil.rgbToHsv(current)
                if (hsv[1] > 0.001f && hsv[2] > 0.001f) h = hsv[0]
                s = hsv[1]; v = hsv[2]
                synced = true
            }
        }

        fun apply() = set(ColorUtil.hsvToRgb(h, s, v))
    }

    private val starPicker = Picker({ AddonsConfig.data.starMobsColor }) { AddonsConfig.data.starMobsColor = it }
    private val starMiniPicker = Picker({ AddonsConfig.data.starMobsMiniColor }) { AddonsConfig.data.starMobsMiniColor = it }
    private val starFelPicker = Picker({ AddonsConfig.data.starMobsFelColor }) { AddonsConfig.data.starMobsFelColor = it }
    private val batPicker = Picker({ AddonsConfig.data.batColor }) { AddonsConfig.data.batColor = it }
    private val portalPicker = Picker({ AddonsConfig.data.scorePortalColor }) { AddonsConfig.data.scorePortalColor = it }
    private val bossTimerPicker = Picker({ AddonsConfig.data.timerColor }) { AddonsConfig.data.timerColor = it }
    private val bossTimerSoonPicker = Picker({ AddonsConfig.data.timerSoonColor }) { AddonsConfig.data.timerSoonColor = it }
    private val simonPicker = Picker({ AddonsConfig.data.simonColor }) { AddonsConfig.data.simonColor = it }
    private val i4Picker = Picker({ AddonsConfig.data.i4Color }) { AddonsConfig.data.i4Color = it }
    private val i4HitPicker = Picker({ AddonsConfig.data.i4HitColor }) { AddonsConfig.data.i4HitColor = it }
    private val gatePicker = Picker({ AddonsConfig.data.gateColor }) { AddonsConfig.data.gateColor = it }
    private val terracottaPicker = Picker({ AddonsConfig.data.terracottaColor }) { AddonsConfig.data.terracottaColor = it }
    private val terracottaSoonPicker = Picker({ AddonsConfig.data.terracottaSoonColor }) { AddonsConfig.data.terracottaSoonColor = it }
    private val blockPicker = Picker({ AddonsConfig.data.blockOverlayColor }) { AddonsConfig.data.blockOverlayColor = it }
    private val blockFillPicker = Picker({ AddonsConfig.data.blockOverlayFillColor }) { AddonsConfig.data.blockOverlayFillColor = it }
    private val etherPicker = Picker({ AddonsConfig.data.etherwarpColor }) { AddonsConfig.data.etherwarpColor = it }
    private val etherFailPicker = Picker({ AddonsConfig.data.etherwarpFailColor }) { AddonsConfig.data.etherwarpFailColor = it }
    private val gyroPicker = Picker({ AddonsConfig.data.gyroColor }) { AddonsConfig.data.gyroColor = it }
    private val gyroCooldownPicker = Picker({ AddonsConfig.data.gyroCooldownColor }) { AddonsConfig.data.gyroCooldownColor = it }
    private val springPicker = Picker({ AddonsConfig.data.springColor }) { AddonsConfig.data.springColor = it }
    private val springReachPicker = Picker({ AddonsConfig.data.springReachColor }) { AddonsConfig.data.springReachColor = it }
    private val springBlockedPicker = Picker({ AddonsConfig.data.springBlockedColor }) { AddonsConfig.data.springBlockedColor = it }
    private val puzzleNowPicker = Picker({ AddonsConfig.data.puzzleNowColor }) { AddonsConfig.data.puzzleNowColor = it }
    private val puzzleNextPicker = Picker({ AddonsConfig.data.puzzleNextColor }) { AddonsConfig.data.puzzleNextColor = it }
    private val puzzleRestPicker = Picker({ AddonsConfig.data.puzzleRestColor }) { AddonsConfig.data.puzzleRestColor = it }
    private val puzzleWrongPicker = Picker({ AddonsConfig.data.puzzleWrongColor }) { AddonsConfig.data.puzzleWrongColor = it }
    private val thornPicker = Picker({ AddonsConfig.data.thornColor }) { AddonsConfig.data.thornColor = it }
    private val bearPicker = Picker({ AddonsConfig.data.thornBearColor }) { AddonsConfig.data.thornBearColor = it }
    private val bowPicker = Picker({ AddonsConfig.data.thornBowColor }) { AddonsConfig.data.thornBowColor = it }
    private val bloodWaitPicker = Picker({ AddonsConfig.data.bloodWaitColor }) { AddonsConfig.data.bloodWaitColor = it }
    private val bloodKillPicker = Picker({ AddonsConfig.data.bloodKillColor }) { AddonsConfig.data.bloodKillColor = it }
    private val uiPicker = Picker({ AddonsConfig.data.uiColor }) { AddonsConfig.data.uiColor = it }
    private val mapPickers = dev.triplea.addons.feature.DungeonMapHud.let { it.COLOR_KEYS.keys + it.CLASS_COLORS.keys }.associateWith { key ->
        Picker({ dev.triplea.addons.feature.DungeonMapHud.color(key) }) { dev.triplea.addons.feature.DungeonMapHud.setColor(key, it) }
    }
    private var dragPicker: Picker? = null
    private var dragMode = 0 // 1 = saturation/brightness square, 2 = hue strip

    /** The color row that is unfolded, one at a time. */
    private var openPicker: Picker? = null

    /** Follows the mouse while you drag in the palette of [picker]. */
    private fun dragged(picker: Picker) {
        picker.sync()
        if (dragPicker === picker) {
            if (dragMode == 1) {
                picker.s = ((curMx - picker.svX).toFloat() / (picker.svW - 1)).coerceIn(0f, 1f)
                picker.v = 1f - ((curMy - picker.svY).toFloat() / (picker.svH - 1)).coerceIn(0f, 1f)
            } else if (dragMode == 2) {
                picker.h = ((curMx - picker.hueX).toFloat() / (picker.hueW - 1)).coerceIn(0f, 0.9999f)
            }
            picker.apply()
        }
    }

    /** Square of saturation and brightness, hue strip and the color, [PALETTE_H] pixels high. */
    private fun drawPalette(ctx: GuiGraphicsExtractor, picker: Picker, x: Int, y: Int, w: Int) {
        val cur = ColorUtil.hsvToRgb(picker.h, picker.s, picker.v)
        val svX = x + 4
        val svY = y
        val svW = w - 8 - 40
        val svH = 56
        picker.svX = svX; picker.svY = svY; picker.svW = svW; picker.svH = svH
        val cell = 4
        val cols = (svW + cell - 1) / cell
        val rows = (svH + cell - 1) / cell
        for (cy in 0 until rows) {
            val y0 = svY + cy * cell
            val y1 = min(y0 + cell, svY + svH)
            if (y1 < viewTop || y0 > viewBottom) continue
            val value = 1f - (cy + 0.5f) / rows
            for (cx0 in 0 until cols) {
                val x0 = svX + cx0 * cell
                ctx.fill(x0, y0, min(x0 + cell, svX + svW), y1, ColorUtil.opaque(ColorUtil.hsvToRgb(picker.h, (cx0 + 0.5f) / cols, value)))
            }
        }
        val mx = svX + (picker.s * (svW - 1)).roundToInt()
        val my = svY + ((1f - picker.v) * (svH - 1)).roundToInt()
        ctx.fill(mx - 2, my - 2, mx + 3, my + 3, C.WHITE)
        ctx.fill(mx - 1, my - 1, mx + 2, my + 2, ColorUtil.opaque(cur))

        val hueY = svY + svH + 6
        picker.hueX = svX; picker.hueY = hueY; picker.hueW = svW; picker.hueH = 8
        var hx = 0
        while (hx < svW) {
            ctx.fill(svX + hx, hueY, svX + min(hx + 2, svW), hueY + 8, ColorUtil.opaque(ColorUtil.hsvToRgb(hx.toFloat() / svW, 1f, 1f)))
            hx += 2
        }
        val hmx = svX + (picker.h * (svW - 1)).roundToInt()
        ctx.fill(hmx - 1, hueY - 2, hmx + 2, hueY + 10, C.WHITE)

        val prX = svX + svW + 8
        ctx.fill(prX, svY, x + w - 4, svY + svH + 14, ColorUtil.opaque(cur))
    }

    private fun clickPalette(picker: Picker, mx: Int, my: Int): Boolean {
        dragMode = when {
            inside(mx, my, picker.svX, picker.svY, picker.svW, picker.svH) -> 1
            inside(mx, my, picker.hueX, picker.hueY - 2, picker.hueW, picker.hueH + 4) -> 2
            else -> return false
        }
        dragPicker = picker
        return true
    }

    /** Name, hex and swatch. Clicking it unfolds the palette below. */
    private fun colorRow(label: String, picker: Picker): Item {
        val open = openPicker === picker
        val h = 20 + ((anim["pick:$label"] ?: if (open) 1f else 0f) * PALETTE_H).roundToInt()
        return Item(h = h, label = label, desc = if (open) "Drag in the square and the strip" else "Click to change it",
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, h)) hoverDesc = if (open) "Drag in the square and the strip" else "Click to change it"
            ease("pick:$label", if (open) 1f else 0f, 18f)
            dragged(picker)
            val cur = ColorUtil.hsvToRgb(picker.h, picker.s, picker.v)
            ctx.text(fnt, label, x + 6, y + 6, C.TEXT, sh)
            val hex = "#" + AddonsConfig.hex(cur)
            ctx.fill(x + w - 28, y + 4, x + w - 6, y + 16, C.LINE)
            ctx.fill(x + w - 27, y + 5, x + w - 7, y + 15, ColorUtil.opaque(cur))
            ctx.text(fnt, hex, x + w - 34 - fnt.width(hex), y + 6, C.MUTED, sh)
            if (h <= 20) return@Item
            val cut = h < 20 + PALETTE_H
            if (cut) ctx.enableScissor(x, max(y, viewTop), x + w, min(y + h, viewBottom))
            drawPalette(ctx, picker, x, y + 20, w)
            if (cut) ctx.disableScissor()
        },
        click = { mx, my, x, y, w, _ ->
            when {
                inside(mx, my, x, y, w, 20) -> { openPicker = if (open) null else picker; true }
                !open -> false
                else -> clickPalette(picker, mx, my)
            }
        },
        )
    }

    init {
        CustomName.menuOpened()
        if (importNext) {
            importNext = false
            readClipboard()
        }
    }

    // ───────────────────────── Your name and your cape ─────────────────────────

    /** Options side by side; [on] says which ones are lit. */
    /** Narrower cells when the name of the option wouldn't fit next to them. */
    private fun cellWidth(label: String, count: Int, wanted: Int, w: Int) = min(wanted, (w - 20 - fnt.width(label)) / count)

    private fun cells(label: String, desc: () -> String, names: List<String>, cell: Int, on: (Int) -> Boolean, pick: (Int) -> Unit) = Item(
        h = 20, label = label, desc = desc(),
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 20)) hoverDesc = desc()
            ctx.text(fnt, label, x + 6, y + 6, C.TEXT, sh)
            val cell = cellWidth(label, names.size, cell, w)
            val bx = x + w - 6 - cell * names.size
            ctx.fill(bx, y + 4, bx + cell * names.size, y + 16, C.LINE)
            names.forEachIndexed { i, n ->
                val x0 = bx + cell * i + (if (i == 0) 1 else 0)
                val p = ease("cell:$label:$i", if (on(i)) 1f else 0f, 20f)
                ctx.fill(x0, y + 5, bx + cell * (i + 1) - 1, y + 15, blend(C.BOX, C.ACCENT, p))
                ctx.text(fnt, n, bx + cell * i + (cell - fnt.width(n)) / 2, y + 6, if (on(i)) C.ON_TEXT else C.MUTED, false)
            }
        },
        click = { mx, my, x, y, w, _ ->
            val cell = cellWidth(label, names.size, cell, w)
            val i = Math.floorDiv(mx - (x + w - 6 - cell * names.size), cell)
            if (i in names.indices && inside(mx, my, x, y, w, 20)) { pick(i); AddonsConfig.save(); true } else false
        },
    )

    private val beamPicker = Picker({ AddonsConfig.data.beamColor }) { AddonsConfig.data.beamColor = it }
    private val beamPicker2 = Picker({ AddonsConfig.data.beamColor2 }) { AddonsConfig.data.beamColor2 = it }
    private val linkPicker = Picker({ AddonsConfig.data.slotLinkColor }) { AddonsConfig.data.slotLinkColor = it }
    private val nameColorPicker = Picker({ AddonsConfig.data.nameColor }) { AddonsConfig.data.nameColor = it }
    private val stopPickers = List(5) { i ->
        Picker({ AddonsConfig.data.nameStops.getOrElse(i) { 0xFFFFFF } }) { if (i in AddonsConfig.data.nameStops.indices) AddonsConfig.data.nameStops[i] = it }
    }

    /** Fades named after the Withers of floor 7. */
    private val READY_FADES = listOf(
        "Necron" to listOf(0x8E1B1B, 0xFF5A3C), "Storm" to listOf(0x3D7BFF, 0x9CF0FF), "Goldor" to listOf(0xFFD24A, 0xC98A1B),
        "Maxor" to listOf(0x7A35D6, 0xF08CFF), "Spirit" to listOf(0xFFFFFF, 0x7FD8D0),
    )
    private val MOVES = listOf(
        "Still" to "The colors stay in place", "Slide" to "The colors travel along your name",
        "Shine" to "A light goes across your name now and then", "Breathe" to "Gets brighter and darker, slowly",
    )

    private fun nameRows(): List<Item> = buildList {
        val d = AddonsConfig.data
        add(folder(NAME_FOLDER))
        add(toggle(tCustomName))
        add(textRow("Name", "What you see instead of your name. Leave it empty to keep your real one with the colors", ownNameField, CustomName.realName))
        add(sub("Colors"))
        add(cells("Color", {
            listOf("One color for the whole name", "Goes from one color to the next", "Every color", "The color of the class you play. It changes when you change class")[AddonsConfig.data.nameMode.coerceIn(0, 3)]
        }, listOf("Solid", "Fade", "Rainbow", "Class"), 52, { AddonsConfig.data.nameMode == it }) { AddonsConfig.data.nameMode = it; openPicker = null })
        when (d.nameMode) {
            NameColors.SOLID -> add(colorRow("Name color", nameColorPicker))
            NameColors.CLASS -> add(cycle("Class", "Follows the class you play. Click to see the others",
                { CustomName.currentClass() }, { stepClass(1) }, { stepClass(-1) }))
            NameColors.FADE -> add(stopsRow())
        }
        add(lettersRow())
        val open = stopPickers.indexOfFirst { it === openPicker }
        if (d.nameMode == NameColors.FADE) {
            if (open in d.nameStops.indices) add(Item(h = PALETTE_H, draw = { ctx, x, y, w -> drawPalette(ctx, stopPickers[open], x, y, w) },
                click = { mx, my, _, _, _, _ -> clickPalette(stopPickers[open], mx, my) }))
            else add(fadesRow())
            add(cycle("Spread", if (d.nameRepeat) "The fade goes and comes back every 8 letters, for long names" else "The first letter gets the first color and the last letter the last one, however long the name is",
                { if (AddonsConfig.data.nameRepeat) "Repeat" else "Whole name" }, { AddonsConfig.data.nameRepeat = !AddonsConfig.data.nameRepeat }))
        }
        val move = d.nameMove.coerceIn(0, 3)
        add(cycle("Movement", MOVES[move].second, { MOVES[AddonsConfig.data.nameMove.coerceIn(0, 3)].first },
            { AddonsConfig.data.nameMove = (AddonsConfig.data.nameMove + 1) % 4 }, { AddonsConfig.data.nameMove = (AddonsConfig.data.nameMove + 3) % 4 }))
        if (move != NameColors.STILL) add(slider("Name speed", "How fast it moves", { AddonsConfig.data.nameSpeed }, { AddonsConfig.data.nameSpeed = it }, 25, 300, 5, "%"))
        add(sub("Letters and places"))
        add(cells("Letters", { "Bold, italic and underline" }, listOf("§lB", "§oI", "§nU"), 22, {
            when (it) { 0 -> AddonsConfig.data.nameBold; 1 -> AddonsConfig.data.nameItalic; else -> AddonsConfig.data.nameUnderline }
        }) {
            val c = AddonsConfig.data
            when (it) { 0 -> c.nameBold = !c.nameBold; 1 -> c.nameItalic = !c.nameItalic; else -> c.nameUnderline = !c.nameUnderline }
        })
        add(cells("Show it in", { "Head is your name tag, which you see in third person. Popups are the ones of TripleAddons" }, listOf("Chat", "Tab", "Head", "Popups"), 44, {
            val c = AddonsConfig.data
            when (it) { 0 -> c.nameInChat; 1 -> c.nameInTab; 2 -> c.nameOverHead; else -> c.nameInPopups }
        }) {
            val c = AddonsConfig.data
            when (it) { 0 -> c.nameInChat = !c.nameInChat; 1 -> c.nameInTab = !c.nameInTab; 2 -> c.nameOverHead = !c.nameOverHead; else -> c.nameInPopups = !c.nameInPopups }
        })
    }

    private fun stepClass(dir: Int) {
        val all = DungeonMapHud.CLASS_COLORS.keys.toList()
        CustomName.previewClass = all[(all.indexOf(CustomName.currentClass()) + dir + all.size) % all.size]
    }

    /** The colors of a fade as swatches, and a + to add another one. [change] gives the list to write in, or null if it can't be changed. */
    private fun stopsRow(
        pickers: List<Picker> = stopPickers,
        read: () -> List<Int> = { AddonsConfig.data.nameStops },
        change: () -> MutableList<Int>? = { AddonsConfig.data.nameStops },
    ): Item {
        val desc = "Click a color to change it, + to add one, right click to remove it"
        fun left(x: Int, w: Int): Int { val n = read().size; return x + w - 6 - n * 19 + 3 - (if (n < 5) 19 else 0) }
        return Item(h = 20, label = "Fade", desc = desc,
            draw = { ctx, x, y, w ->
                if (rowHover(x, y, w, 20)) hoverDesc = desc
                ctx.text(fnt, "Fade", x + 6, y + 6, C.TEXT, sh)
                val stops = read()
                var bx = left(x, w)
                for (i in stops.indices) {
                    dragged(pickers[i])
                    ctx.fill(bx, y + 4, bx + 16, y + 16, if (openPicker === pickers[i]) C.WHITE else C.LINE)
                    ctx.fill(bx + 1, y + 5, bx + 15, y + 15, ColorUtil.opaque(stops[i]))
                    bx += 19
                }
                if (stops.size < 5) { drawBox(ctx, bx, y + 4, 16, 12, false); ctx.text(fnt, "+", bx + 6, y + 6, C.TEXT, false) }
            },
            click = { mx, my, x, y, w, button ->
                val size = read().size
                val i = Math.floorDiv(mx - left(x, w), 19)
                if (my !in y + 3 until y + 17 || i < 0 || i > size || i > 4) false else {
                    val stops = if (i == size || button == InputCompat.MOUSE_BUTTON_RIGHT) change() ?: return@Item true else mutableListOf()
                    if (i == size) {
                        val hsv = ColorUtil.rgbToHsv(stops.last())
                        stops.add(ColorUtil.hsvToRgb(hsv[0] + 0.12f, 0.6f, 1f))
                        openPicker = pickers[i]
                    } else if (button == InputCompat.MOUSE_BUTTON_RIGHT) {
                        if (stops.size > 2) stops.removeAt(i)
                        openPicker = null
                    } else openPicker = if (openPicker === pickers[i]) null else pickers[i]
                    AddonsConfig.save()
                    true
                }
            },
        )
    }

    /** One block per letter with the color it has right now. */
    private fun lettersRow() = Item(h = 22, draw = { ctx, x, y, w ->
        val t = CustomName.text()
        val each = ((w - 12) / t.length).coerceIn(7, 40)
        t.forEachIndexed { i, ch ->
            val c = CustomName.colorOf(i)
            val x0 = x + 6 + i * each
            ctx.fill(x0, y + 2, x0 + each - 1, y + 18, ColorUtil.opaque(c))
            val luma = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
            val s = ch.toString()
            ctx.text(fnt, s, x0 + (each - fnt.width(s)) / 2, y + 6, if (luma < 90) C.WHITE else 0xFF101114.toInt(), false)
        }
    })

    private fun fadesRow(pick: (List<Int>) -> Unit = { AddonsConfig.data.nameStops = it.toMutableList() }): Item {
        val desc = "Fades to start from. You can change them after"
        fun each(w: Int) = (w - 12) / READY_FADES.size
        return Item(h = 32, label = "Ready-made", desc = desc,
            draw = { ctx, x, y, w ->
                if (rowHover(x, y, w, 32)) hoverDesc = desc
                ctx.text(fnt, "Ready-made", x + 6, y + 6, C.TEXT, sh)
                READY_FADES.forEachIndexed { i, (name, stops) ->
                    val x0 = x + 6 + i * each(w)
                    var lx = x0
                    name.forEachIndexed { j, ch ->
                        ctx.text(fnt, ch.toString(), lx, y + 20, ColorUtil.opaque(NameColors.ramp(stops, j / (name.length - 1.0))), sh)
                        lx += fnt.width(ch.toString())
                    }
                    if (rowHover(x0, y + 17, each(w), 13)) ctx.fill(x0, y + 29, lx - 1, y + 30, ColorUtil.opaque(stops[1]))
                }
            },
            click = { mx, my, x, y, w, _ ->
                val i = Math.floorDiv(mx - x - 6, each(w))
                if (i in READY_FADES.indices && my in y + 16 until y + 31) {
                    pick(READY_FADES[i].second); AddonsConfig.save(); true
                } else false
            },
        )
    }

    // ───────────────────────── Terminals ─────────────────────────

    private val tTerminals = Toggle("terminals", "Terminal menu", "Shows only what you have to click. Turn off the terminal solver of your other mods", { AddonsConfig.data.terminalMenu }) {
        AddonsConfig.data.terminalMenu = it
    }
    private val tMelody = Toggle("melodymsg", "Tell the party about Melody", "Says in party chat how far your Melody is. Only in the boss room", { AddonsConfig.data.melodyMessage }) {
        AddonsConfig.data.melodyMessage = it
    }

    private var lookFullAt = 0L

    /** Changes the look you use. The ready-made ones stay as they are: you get a copy to change. */
    private fun changeLook(change: (TerminalLook) -> Unit) {
        val before = lookListHeight()
        val look = TerminalLook.edit()
        // A new look makes the list above longer: the row under the mouse stays where it is
        scroll += lookListHeight() - before
        if (look == null) lookFullAt = System.currentTimeMillis() else change(look)
    }

    /** What changes above the options when you have one look more, or one of yours in use. */
    private fun lookListHeight(): Int {
        val own = AddonsConfig.data.terminalOwn
        return (own.size + LOOKS_ROW - 1) / LOOKS_ROW * LOOK_H + (if (own.any { it === TerminalLook.current }) 36 else 0)
    }

    private val lookPicker = Picker({ TerminalLook.current.solid }) { c -> changeLook { it.solid = c } }
    private val lookSecondPicker = Picker({ TerminalLook.current.second }) { c -> changeLook { it.second = c } }
    private val lookBackPicker = Picker({ TerminalLook.current.background }) { c -> changeLook { it.background = c } }
    private val lookStopPickers = List(5) { i ->
        Picker({ TerminalLook.current.stops.getOrElse(i) { 0xFFFFFF } }) { c -> changeLook { if (i in it.stops.indices) it.stops[i] = c } }
    }
    private val LOOK_MOVES = listOf(
        "Still" to "The colors stay in place", "Slide" to "The colors travel across the terminal",
        "Shine" to "A light goes across it now and then", "Breathe" to "Gets brighter and darker, slowly",
    )
    private val LOOK_EFFECTS = listOf("None", "Pop", "Sink", "Ring")

    private fun terminalRows(): List<Item> = buildList {
        val d = AddonsConfig.data
        val now = TerminalLook.current
        add(folder(TERMINALS_FOLDER))
        add(toggle(tTerminals))
        add(button("Practice", "One terminal after another, as in the boss. Nothing is sent to the server. Also with /ta terminals") { TerminalPractice.open(this@AddonsScreen) })
        add(lookList())
        if (d.terminalOwn.any { it === now }) add(textRow("Name of this look", "Up to 12 letters", lookNameField, "Custom"))
        add(cells("Style", { "Plates fills the slots, Lines only draws their edges" }, listOf("Plates", "Lines"), 52, { TerminalLook.current.lines == (it == 1) }) { i -> changeLook { it.lines = i == 1 } })
        add(cells("Color", {
            listOf("One color for all", "The strongest color is for what you click. The bar and the rows of Melody go from one to the next", "Every color", "The color of the class you play. It changes when you change class")[TerminalLook.current.mode.coerceIn(0, 3)]
        }, listOf("Solid", "Fade", "Rainbow", "Class"), 52, { TerminalLook.current.mode == it }) { i -> changeLook { it.mode = i }; openPicker = null })
        if (now.mode == NameColors.SOLID) add(colorRow("Terminal color", lookPicker))
        if (now.mode == NameColors.FADE) {
            add(stopsRow(lookStopPickers, { TerminalLook.current.stops }) { changeLook { }; TerminalLook.edit()?.stops })
            val open = lookStopPickers.indexOfFirst { it === openPicker }
            if (open in now.stops.indices) add(Item(h = PALETTE_H, draw = { ctx, x, y, w -> drawPalette(ctx, lookStopPickers[open], x, y, w) },
                click = { mx, my, _, _, _, _ -> clickPalette(lookStopPickers[open], mx, my) }))
            else add(fadesRow { stops -> changeLook { it.stops = stops.toMutableList() } })
        }
        val move = now.move.coerceIn(0, 3)
        fun step(by: Int) = changeLook { it.move = Math.floorMod(it.move + by, 4) }
        add(cycle("Movement", LOOK_MOVES[move].second, { LOOK_MOVES[TerminalLook.current.move.coerceIn(0, 3)].first }, { step(1) }, { step(-1) }))
        if (move != NameColors.STILL) add(slider("Speed", "How fast it moves", { TerminalLook.current.speed }, { v -> changeLook { it.speed = v } }, 25, 300, 5, "%"))
        add(sub("Slots"))
        add(colorRow("Right click color", lookSecondPicker))
        add(colorRow("Background color", lookBackPicker))
        add(slider("Background", "Opacity of the box behind the slots", { TerminalLook.current.opacity }, { v -> changeLook { it.opacity = v } }, 0, 100, 5, "%"))
        add(slider("Space between slots", "A click in the space counts for the slot next to it", { TerminalLook.current.gap }, { v -> changeLook { it.gap = v } }, 0, 8, 1, ""))
        add(slider("Round corners", "0 is a square", { TerminalLook.current.round }, { v -> changeLook { it.round = v } }, 0, 10, 1, ""))
        fun effect(by: Int) = changeLook { it.effect = Math.floorMod(it.effect + by, LOOK_EFFECTS.size) }
        add(sub("Clicks"))
        addAll(extras(Extras.Place.TERMINALS))
        add(cycle("Click effect", "What a slot does when you click it", { LOOK_EFFECTS[TerminalLook.current.effect.coerceIn(LOOK_EFFECTS.indices)] }, { effect(1) }, { effect(-1) }))
        fun sound(by: Int) = changeLook {
            it.sound = Math.floorMod(it.sound + by, TerminalMenu.SOUNDS.size)
            TerminalMenu.play(it.sound, it.volume)
        }
        add(cycle("Click sound", "It gets higher as you finish", { TerminalMenu.SOUNDS[TerminalLook.current.sound.coerceIn(TerminalMenu.SOUNDS.indices)] }, { sound(1) }, { sound(-1) }))
        if (now.sound > 0) add(slider("Volume", "Of the click sound", { TerminalLook.current.volume }, { v -> changeLook { if (it.volume != v) { it.volume = v; TerminalMenu.play(it.sound, v) } } }, 0, 100, 10, "%"))
        add(sub("For all the looks"))
        add(slider("Terminal size", "In the game. The one on the right doesn't change", { AddonsConfig.data.terminalSize }, { AddonsConfig.data.terminalSize = it }, 50, 200, 5, "%"))
        add(cells("Numbers lit up", { "In Click in order, counting the one to click now" }, listOf("1", "2", "3", "4", "All"), 24, { AddonsConfig.data.terminalAhead == AHEAD[it] }) { AddonsConfig.data.terminalAhead = AHEAD[it] })
        add(cells("Show", { "Path joins the numbers. Slots are the ones you don't have to click. Result is your time when you finish" },
            listOf("Title", "Time", "Bar", "Path", "Slots", "Result"), 40, {
                val c = AddonsConfig.data
                when (it) { 0 -> c.terminalTitle; 1 -> c.terminalTime; 2 -> c.terminalProgress; 3 -> c.terminalPath; 4 -> c.terminalSlots; else -> c.terminalResult }
            }) {
            val c = AddonsConfig.data
            when (it) {
                0 -> c.terminalTitle = !c.terminalTitle; 1 -> c.terminalTime = !c.terminalTime; 2 -> c.terminalProgress = !c.terminalProgress
                3 -> c.terminalPath = !c.terminalPath; 4 -> c.terminalSlots = !c.terminalSlots; else -> c.terminalResult = !c.terminalResult
            }
        })
    }

    /** The ready-made looks, and yours under them. */
    private fun lookList(): Item {
        val own = AddonsConfig.data.terminalOwn
        val perRow = LOOKS_ROW
        val stepY = LOOK_H
        val readyRows = (TerminalLook.READY.size + perRow - 1) / perRow
        val ownY = 18 + readyRows * stepY
        val h = ownY + 14 + (own.size + perRow - 1) / perRow * stepY
        val desc = "Click one to use it. Changing a ready-made one gives you a copy. Right click one of yours to delete it"
        fun each(w: Int) = (w - 12) / perRow
        fun place(i: Int, w: Int): IntArray {
            val mine = i >= TerminalLook.READY.size
            val n = if (mine) i - TerminalLook.READY.size else i
            return intArrayOf(6 + n % perRow * each(w), (if (mine) ownY + 14 else 18) + n / perRow * stepY)
        }
        fun at(mx: Int, my: Int, x: Int, y: Int, w: Int) = (TerminalLook.READY.indices.last + 1 + own.size).let { n ->
            (0 until n).firstOrNull { val p = place(it, w); inside(mx, my, x + p[0], y + p[1], each(w) - 4, stepY - 3) } ?: -1
        }
        return Item(h = h, label = "Look", desc = desc,
            draw = { ctx, x, y, w ->
                val over = if (rowHover(x, y, w, h)) { hoverDesc = desc; at(curMx, curMy, x, y, w) } else -1
                ctx.text(fnt, "Ready-made looks", x + 6, y + 6, C.TEXT, sh)
                val full = System.currentTimeMillis() - lookFullAt < 4000
                val note = if (full) "No room for more: delete one first" else if (own.isEmpty()) "Change anything below to make your own" else ""
                ctx.text(fnt, "Yours", x + 6, y + ownY + 3, C.TEXT, sh)
                ctx.text(fnt, note, x + 6 + fnt.width("Yours") + 8, y + ownY + 3, if (full) C.DANGER else C.MUTED, sh)
                val now = TerminalLook.current
                (TerminalLook.READY + own).forEachIndexed { i, look ->
                    val p = place(i, w)
                    val x0 = x + p[0]; val y0 = y + p[1]; val bw = each(w) - 4
                    if (y0 > viewBottom || y0 + stepY < viewTop) return@forEachIndexed
                    drawBox(ctx, x0, y0, bw, 20, look === now)
                    pixels(ctx) { s -> TerminalArt.swatches(ctx, look, ((x0 + 1) * s).roundToInt(), ((y0 + 1) * s).roundToInt(), ((bw - 2) * s).roundToInt(), (18 * s).roundToInt(), s) }
                    if (over == i) ctx.fill(x0 + 1, y0 + 1, x0 + bw - 1, y0 + 19, C.HOVER_ROW)
                    val label = fit(look.name, bw)
                    ctx.text(fnt, label, x0 + (bw - fnt.width(label)) / 2, y0 + 23, if (look === now) C.TEXT else C.MUTED, sh)
                }
            },
            click = { mx, my, x, y, w, button ->
                val i = at(mx, my, x, y, w)
                if (i < 0) false else {
                    val look = (TerminalLook.READY + own).getOrNull(i) ?: return@Item true
                    if (button == InputCompat.MOUSE_BUTTON_RIGHT) {
                        if (own.remove(look) && AddonsConfig.data.terminalLook == look.name) AddonsConfig.data.terminalLook = TerminalLook.READY[0].name
                        lookFullAt = 0L
                    } else AddonsConfig.data.terminalLook = look.name
                    openPicker = null
                    AddonsConfig.save()
                    true
                }
            },
        )
    }

    /** Draws in pixels of the window; [draw] gets how many there are in one of the menu. */
    private fun pixels(ctx: GuiGraphicsExtractor, draw: (Float) -> Unit) {
        val s = Minecraft.getInstance().window.guiScale * k
        ctx.pose().pushMatrix()
        ctx.pose().scale(1f / s, 1f / s)
        draw(s)
        ctx.pose().popMatrix()
    }

    private val READY_MELODY = listOf("Melody {percent}", "Melody {done}", "Melody {bar} {percent}", "On Melody, {left} to go")
    private val MELODY_WORDS = listOf("Percent", "Done", "Left", "Bar")

    private fun melodyRows(): List<Item> = buildList {
        add(folder(MELODY_FOLDER))
        add(toggle(tMelody))
        val desc = "Click the box and write. The buttons put in what changes"
        add(Item(h = 36, label = "Message", desc = desc,
            draw = { ctx, x, y, w ->
                if (rowHover(x, y, w, 36)) hoverDesc = desc
                ctx.text(fnt, "Message", x + 6, y + 3, C.MUTED, sh)
                drawBox(ctx, x + 2, y + 13, w - 4, 20, melodyField.focused)
                melodyField.draw(ctx, x + 2, y + 13, w - 4, 20, curMx, C.TEXT, "Melody") { t ->
                    val line = Component.empty()
                    var from = 0
                    for (m in WORD.findAll(t)) {
                        line.append(Component.literal(t.substring(from, m.range.first)))
                        line.append(Component.literal(m.value).withStyle { it.withColor(C.ACCENT and 0xFFFFFF) })
                        from = m.range.last + 1
                    }
                    line.append(Component.literal(t.substring(from)))
                }
                drawnFields.add(melodyField)
            }))
        add(cells("Add", { "Percent is 67%, Done is 2/3, Left is the rows you have left and Bar is [##-]" }, MELODY_WORDS, 48, { false }) { melodyField.add("{${MelodyMessage.WORDS[it]}}") })
        add(cycle("Ready-made message", "Messages to start from. You can change them after",
            { if (AddonsConfig.data.melodyText in READY_MELODY) MelodyMessage.fill(AddonsConfig.data.melodyText, 2, 3) else "Yours" }, { stepMelody(1) }, { stepMelody(-1) }, room = 150))
        add(cells("Send it", { "Each one is sent once per terminal" }, listOf("Opening", "1 row", "2 rows", "Finished"), 52, { AddonsConfig.data.melodyWhen[it] }) {
            AddonsConfig.data.melodyWhen[it] = !AddonsConfig.data.melodyWhen[it]
        })
    }

    private fun stepMelody(by: Int) {
        val i = READY_MELODY.indexOf(AddonsConfig.data.melodyText)
        AddonsConfig.data.melodyText = READY_MELODY[if (i < 0) 0 else Math.floorMod(i + by, READY_MELODY.size)]
    }

    private val demos = HashMap<TerminalType, TerminalMenu.Demo>()
    private var demoType = TerminalType.NUMBERS
    private var demoOf: TerminalMenu.Demo? = null
    /** The line with the name of the terminal, to change it. */
    private var demoLine = intArrayOf(0, 0, 0, 0)

    /** A terminal that works, with the look you are choosing. Returns the height used. */
    private fun drawDemo(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, melody: Boolean): Int {
        val type = if (melody) TerminalType.MELODY else demoType
        var top = y + 10
        demoLine = if (melody) intArrayOf(0, 0, 0, 0) else intArrayOf(x + 6, top - 4, w - 12, 16)
        if (!melody) {
            val over = inside(curMx, curMy, demoLine[0], demoLine[1], demoLine[2], demoLine[3])
            ctx.text(fnt, "<", x + 10, top, if (over && curMx < x + w / 2) C.WHITE else C.MUTED, sh)
            ctx.text(fnt, ">", x + w - 10 - fnt.width(">"), top, if (over && curMx >= x + w / 2) C.WHITE else C.MUTED, sh)
            ctx.text(fnt, type.label, x + (w - fnt.width(type.label)) / 2, top, C.TEXT, sh)
            top += 16
        }
        val room = min(if (melody) 84 else 112, h - 110).coerceAtLeast(50)
        try {
            val demo = demos.getOrPut(type) { TerminalMenu.Demo(type) }
            pixels(ctx) { s ->
                demo.draw(ctx, TerminalLook.current, ((x + w / 2f) * s).roundToInt(), ((top + room / 2f) * s).roundToInt(), s, ((w - 12) * s).toInt(), (room * s).toInt(),
                    curMx * s.toDouble(), curMy * s.toDouble())
            }
            demoOf = demo
        } catch (_: Throwable) {
            demoOf = null
            ctx.text(fnt, "Join a world to see it", x + 10, top + 10, C.FAINT, sh)
        }
        top += room + 8
        if (melody) {
            val done = (demoOf?.done ?: 1).coerceAtLeast(1)
            for (line in wrap("§9Party §8> §f${Minecraft.getInstance().user.name}: " + MelodyMessage.fill(AddonsConfig.data.melodyText, done, 3), w - 20)) {
                ctx.text(fnt, line, x + 10, top, C.WHITE, sh)
                top += 10
            }
            top += 5
        }
        return top - y
    }

    private fun clickDemo(mx: Int, my: Int, button: Int): Boolean {
        val look = look() ?: return false
        if (detailW == 0 || !look.startsWith("BOSSES/")) return false
        if (inside(mx, my, demoLine[0], demoLine[1], demoLine[2], demoLine[3])) {
            val all = TerminalType.entries
            demoType = all[Math.floorMod(demoType.ordinal + (if (mx < demoLine[0] + demoLine[2] / 2) -1 else 1), all.size)]
            return true
        }
        val s = Minecraft.getInstance().window.guiScale * k.toDouble()
        return demoOf?.click(mx * s, my * s, button == InputCompat.MOUSE_BUTTON_RIGHT) == true
    }

    private fun capeRows(): List<Item> = buildList {
        add(folder(CAPE_FOLDER))
        add(toggle(tCustomCape))
        add(capeList())
        // Reading the folder and the file only matters while the folder is open
        val now = CustomCape.showing.takeIf { opened() == "VISUAL/$CAPE_FOLDER" }
        val own = !AddonsConfig.data.cape.startsWith("mod:")
        add(button(if (own) "Adjust the picture" else "Use a picture or GIF", "Move, zoom, turn or cut it, and choose which part of a GIF you want") {
            if (own) editCape() else chooseCape()
        })
        if (own && LookServer.available) addAll(shareCapeRows())
        if (own) add(cycle("Read the file as", when (CustomCape.options().readAs) {
            1 -> "A cape file, with its front and back"
            2 -> "A normal picture or GIF. It covers the back of the cape"
            else -> "Works out by itself if it's a cape or a normal picture"
        }, { when (CustomCape.options().readAs) { 1 -> "Cape"; 2 -> "Picture"; else -> if (now == null) "Auto" else if (now.picture) "Auto: picture" else "Auto: cape" } },
            { stepRead(1) }, { stepRead(2) }))
        if (now != null && now.frames.size > 1) add(slider("Cape speed", "100% is the speed of the file",
            { CustomCape.options().speed }, { CustomCape.options().speed = it }, 25, 300, 5, "%"))
        add(sub("More"))
        add(toggle(tCapeElytra))
        add(button("Open capes folder", "PNG, GIF or JPG files here show up in the list") { FileDialog.openFolder(CustomCape.folder) })
    }

    private fun stepRead(by: Int) {
        val o = CustomCape.options()
        o.readAs = (o.readAs + by) % 3
        CustomCape.refreshThumb()
    }

    /** Pictures of the capes, and a + for a file of yours. */
    private fun capeList(): Item {
        val cellW = 29
        val cellH = 40
        val list = if (opened() == "VISUAL/$CAPE_FOLDER" || searchText.isNotBlank()) CustomCape.list() else emptyList()
        val perRow = ((cw - 20) / cellW).coerceAtLeast(1)
        val rows = list.size / perRow + 1
        val desc = "Click one to wear it. + opens a file, or drop it on the menu. The pencil adjusts yours, and right click takes it off the list"
        fun at(mx: Int, my: Int, x: Int, y: Int): Int {
            val c = Math.floorDiv(mx - x - 6, cellW)
            val r = Math.floorDiv(my - y - 18, cellH)
            return if (c !in 0 until perRow || r !in 0 until rows || (mx - x - 6) % cellW >= 24) -1 else r * perRow + c
        }
        fun onPencil(mx: Int, my: Int, x: Int, y: Int, i: Int) = inside(mx, my, x + 6 + i % perRow * cellW + 13, y + 18 + i / perRow * cellH, 11, 11)
        return Item(h = 20 + rows * cellH, label = "Cape", desc = desc,
            draw = { ctx, x, y, w ->
                val over = if (rowHover(x, y, w, 20 + rows * cellH)) { hoverDesc = desc; at(curMx, curMy, x, y) } else -1
                ctx.text(fnt, "Cape", x + 6, y + 6, C.TEXT, sh)
                val now = System.currentTimeMillis()
                val note = if (now < capeNoteUntil) capeNote else CustomCape.problem.takeIf { AddonsConfig.data.customCape }.orEmpty()
                val name = note.ifEmpty { (list.getOrNull(over) ?: CustomCape.current())?.name ?: "" }
                val shown = fit(name, w - 50)
                ctx.text(fnt, shown, x + w - 6 - fnt.width(shown), y + 6, if (note.isEmpty()) C.MUTED else C.DANGER, sh)
                for (i in 0..list.size) {
                    val x0 = x + 6 + i % perRow * cellW
                    val y0 = y + 18 + i / perRow * cellH
                    val cape = list.getOrNull(i)
                    drawBox(ctx, x0, y0, 24, 36, cape != null && cape.id == AddonsConfig.data.cape)
                    if (cape == null) { ctx.text(fnt, "+", x0 + 10, y0 + 14, if (over == i) C.ACCENT else C.TEXT, false); continue }
                    val t = CustomCape.thumb(cape)
                    if (t == null) continue
                    if (t.texture == null) { ctx.text(fnt, "?", x0 + 10, y0 + 14, C.DANGER, false); continue }
                    ctx.blit(t.texture, x0 + 2, y0 + 2, x0 + 22, y0 + 34, 0f, 1f, 0f, 1f)
                    if (t.animated) {
                        ctx.fill(x0 + 15, y0 + 26, x0 + 22, y0 + 34, 0xC0000000.toInt())
                        for (k in 0..2) ctx.fill(x0 + 17 + k, y0 + 27 + k, x0 + 18 + k, y0 + 33 - k, C.WHITE)
                    }
                    if (over == i) ctx.fill(x0 + 1, y0 + 1, x0 + 23, y0 + 35, C.HOVER_ROW)
                    if (cape.file != null) {
                        val on = over == i && onPencil(curMx, curMy, x, y, i)
                        if (on) hoverDesc = "Adjust this picture"
                        ctx.fill(x0 + 13, y0 + 2, x0 + 22, y0 + 11, if (on) C.ACCENT else 0xC0000000.toInt())
                        val ink = if (on) C.ON_TEXT else C.WHITE
                        for (k in 0..3) ctx.fill(x0 + 15 + k, y0 + 7 - k, x0 + 17 + k, y0 + 9 - k, ink)
                        ctx.fill(x0 + 14, y0 + 9, x0 + 15, y0 + 10, ink)
                    }
                }
            },
            click = { mx, my, x, y, _, button ->
                val i = at(mx, my, x, y)
                val cape = list.getOrNull(i)
                when {
                    cape != null && button == InputCompat.MOUSE_BUTTON_RIGHT -> { CustomCape.remove(cape); true }
                    cape != null -> {
                        AddonsConfig.data.cape = cape.id
                        AddonsConfig.data.customCape = true
                        AddonsConfig.save()
                        if (cape.file != null && onPencil(mx, my, x, y, i)) editCape()
                        true
                    }
                    i == list.size && i >= 0 -> { chooseCape(); true }
                    else -> false
                }
            },
        )
    }


    /** Sizes to start from: name, height and width in percent. */
    private val READY_SIZES = listOf(Triple("Normal", 100, 100), Triple("Mini", 45, 45), Triple("Giant", 200, 200), Triple("Tall", 160, 85), Triple("Wide", 80, 190))

    private fun sizeRows(): List<Item> {
        val d = AddonsConfig.data
        return listOf(
            folder(SIZE_FOLDER),
            toggle(tOwnSize),
            cells("Ready-made", { "Sizes to start from. You can change them after" }, READY_SIZES.map { it.first }, 42,
                { val c = AddonsConfig.data; c.ownSizeAll == 100 && c.ownSizeHeight == READY_SIZES[it].second && c.ownSizeWidth == READY_SIZES[it].third }) {
                d.ownSizeAll = 100; d.ownSizeHeight = READY_SIZES[it].second; d.ownSizeWidth = READY_SIZES[it].third
                d.ownSize = true
            },
            slider("Size", "Everything at once", { d.ownSizeAll }, { d.ownSizeAll = it }, 25, 300, 5, "%"),
            slider("Height", "Only how tall you are", { d.ownSizeHeight }, { d.ownSizeHeight = it }, 25, 300, 5, "%"),
            slider("Thickness", "Only how wide you are", { d.ownSizeWidth }, { d.ownSizeWidth = it }, 25, 300, 5, "%"),
        )
    }

    /** What is going on, at the right of its label. */
    private fun status(label: String, desc: () -> String, value: () -> kotlin.Pair<String, Boolean>) = Item(
        h = 20, label = label, desc = desc(),
        draw = { ctx, x, y, w ->
            if (rowHover(x, y, w, 20)) hoverDesc = desc()
            val (text, bad) = value()
            ctx.text(fnt, label, x + 6, y + 6, C.TEXT, sh)
            ctx.text(fnt, text, x + w - 6 - fnt.width(text), y + 6, if (bad) C.DANGER else C.MUTED, sh)
        },
    )

    /** In the folder of your cape too, when it is a file of yours: that is where you look for it. */
    private fun shareCapeRows(): List<Item> = buildList {
        add(toggle(tShareCapeFile))
        if (SharedLooks.ownFile()) add(status("Your cape file", {
            when {
                !AddonsConfig.data.sharing -> "Turn on \"Share my look\" in Other players first"
                AddonsConfig.data.shareCapeFile -> "Somebody looks at it before the others can see it, also when you adjust it. If it is big, they get a smaller copy"
                else -> "Turn on \"Share my cape files\" and send it, so the others see it"
            }
        }, SharedLooks::capeStatus))
        val d = AddonsConfig.data
        if (SharedLooks.ownFile() && d.sharing && d.shareCapeFile && (CustomCape.neverSent || CustomCape.changedSinceSent)) {
            add(button("Send for approval", "Sends your cape as you see it now. Each access is for one cape: once it is approved you can adjust it, but not change it for another picture") { CustomCape.send() })
        }
    }

    private fun shareRows(): List<Item> = if (!LookServer.available) emptyList() else buildList {
        val d = AddonsConfig.data
        add(folder(SHARE_FOLDER))
        add(toggle(tShareLook))
        add(button("What is sent", "What the others see, what our server keeps and what it never gets") { Minecraft.getInstance().gui.setScreen(ShareScreen(this@AddonsScreen)) })
        add(status("Your look", {
            if (SharedLooks.isMaker) "The others see your name with your text and your colors"
            else "The others see your real name with your colors. Your own text is not shared"
        }, SharedLooks::shareStatus))
        add(status("What they see", { "The colors of your name, always. Your size and a cape of yours need access, and the author of the mod gives it. The capes of the mod are only for you" }, SharedLooks::accessStatus))
        addAll(shareCapeRows())
        add(sub("What you see"))
        add(toggle(tSeeLooks))
        if (d.seeLooks) {
            add(cells("See their", { "What you see of the players who share it" }, listOf("Names", "Capes", "Sizes"), 44, { listOf(d.seeLookNames, d.seeLookCapes, d.seeLookSizes)[it] }) {
                when (it) { 0 -> d.seeLookNames = !d.seeLookNames; 1 -> d.seeLookCapes = !d.seeLookCapes; else -> d.seeLookSizes = !d.seeLookSizes }
            })
            add(status("Sharing here", { "Players in this lobby who share their look. The list is updated every 2 minutes" }, SharedLooks::seeStatus))
        }
        if (!SharedLooks.isMaker) add(toggle(tSeeMaker))
        add(toggle(tBrand))
    }

    private var rejecting = ""
    private var rejectingUntil = 0L

    /** Only for the ones who approve the capes. */
    private fun reviewRows(): List<Item> = if (!CapeReviews.mine) emptyList() else buildList {
        add(folder(REVIEW_FOLDER))
        val waiting = CapeReviews.list.count { !it.approved }
        add(status("Waiting", { "New ones show up in the chat. The list is updated every 2 minutes" }, {
            if (CapeReviews.problem.isNotEmpty()) CapeReviews.problem to true else "$waiting" to false
        }))
        CapeReviews.list.forEach { add(reviewRow(it)) }
    }

    /** A cape of a player: how it looks, everything the game can draw of it (the inside and the elytra too) and what to do. When it was adjusted, the one from before is under it. */
    private fun reviewRow(r: LookServer.Review): Item {
        val h = if (r.replaces == null) 88 else 172
        val buttons = if (r.approved) listOf("Remove") else listOf("Approve", "Reject")
        val bw = 52
        val key = r.hash + r.owner
        fun over(mx: Int, my: Int, x: Int, y: Int, w: Int) = buttons.indices.firstOrNull { inside(mx, my, x + w - 6 - bw, y + 18 + it * 20, bw, 16) } ?: -1
        return Item(h = h, label = CapeReviews.nameOf(r), searchable = false,
            draw = { ctx, x, y, w ->
                val at = if (rowHover(x, y, w, h)) over(curMx, curMy, x, y, w) else -1
                val picture = CapeReviews.picture(r.hash)
                val before = r.replaces?.let(CapeReviews::picture)
                ctx.text(fnt, CapeReviews.nameOf(r), x + 6, y + 6, C.TEXT, sh)
                val note = if (picture == null) "Loading" else if (r.approved) "Approved" else if (picture.second.frames.size > 1) "${picture.second.frames.size} frames" else if (r.replaces != null) "Adjusted" else ""
                ctx.text(fnt, note, x + w - 6 - fnt.width(note), y + 6, C.MUTED, sh)
                val ready = picture != null && (r.replaces == null || before != null)
                fun show(id: Identifier, top: Int) {
                    ctx.blit(id, x + 6, top, x + 46, top + 64, 1 / 64f, 11 / 64f, 1 / 32f, 17 / 32f)
                    ctx.fill(x + 52, top, x + 144, top + 44, C.BOX)
                    ctx.blit(id, x + 52, top, x + 144, top + 44, 0f, 46 / 64f, 0f, 22 / 32f)
                }
                if (picture != null) show(picture.first, y + 18)
                if (r.replaces != null) {
                    ctx.text(fnt, "The one they have now", x + 6, y + 90, C.MUTED, sh)
                    if (before != null) show(before.first, y + 102)
                }
                buttons.forEachIndexed { i, name ->
                    val y0 = y + 18 + i * 20
                    val sure = name != "Approve" && rejecting == key && System.currentTimeMillis() < rejectingUntil
                    val text = if (sure) "Sure?" else name
                    drawBox(ctx, x + w - 6 - bw, y0, bw, 16, at == i && ready)
                    ctx.text(fnt, text, x + w - 6 - bw + (bw - fnt.width(text)) / 2, y0 + 4, if (!ready) C.FAINT else if (sure) C.DANGER else C.TEXT, false)
                }
            },
            click = { mx, my, x, y, w, _ ->
                val i = over(mx, my, x, y, w)
                when {
                    // Nothing is decided without having seen it
                    i < 0 || CapeReviews.picture(r.hash) == null || (r.replaces != null && CapeReviews.picture(r.replaces) == null) -> false
                    buttons[i] == "Approve" -> { CapeReviews.decide(r, true); true }
                    rejecting == key && System.currentTimeMillis() < rejectingUntil -> { rejecting = ""; CapeReviews.decide(r, false); true }
                    else -> { rejecting = key; rejectingUntil = System.currentTimeMillis() + 3000; true }
                }
            },
        )
    }

    private val BEAM_SHAPES = listOf(
        "Straight" to "A clean line", "Spiral" to "Turns around the line", "Lightning" to "Jumps around like lightning", "Pulses" to "Bright pieces that travel along it",
    )
    private val BEAM_ENDS = listOf(
        "Fades" to "Gets more see-through until it's gone", "Thins" to "Gets thinner until it's gone", "Leaves" to "Goes away from your hand to the end", "Cuts" to "Disappears at once",
    )

    private fun beamRows(): List<Item> = buildList {
        val d = AddonsConfig.data
        add(folder(BEAM_FOLDER))
        add(toggle(tMageBeam))
        add(sub("Look"))
        add(cells("Shape", { BEAM_SHAPES[d.beamShape.coerceIn(0, 3)].second }, BEAM_SHAPES.map { it.first }, 52, { d.beamShape == it }) { d.beamShape = it })
        add(cells("Beam color", {
            listOf("One color", "Goes from the first color to the second", "Every color", "The Mage color of your dungeon map")[d.beamMode.coerceIn(0, 3)]
        }, listOf("Solid", "Fade", "Rainbow", "Mage"), 52, { d.beamMode == it }) { d.beamMode = it; openPicker = null })
        if (d.beamMode <= 1) add(colorRow(if (d.beamMode == 1) "First color" else "Main color", beamPicker))
        if (d.beamMode == 1) add(colorRow("Second color", beamPicker2))
        val move = d.beamMove.coerceIn(0, 3)
        add(cycle("Color movement", listOf("The colors stay in place", "The colors travel along the beam", "A light goes across the beam", "Gets brighter and darker, slowly")[move],
            { MOVES[d.beamMove.coerceIn(0, 3)].first }, { d.beamMove = (d.beamMove + 1) % 4 }, { d.beamMove = (d.beamMove + 3) % 4 }))
        if (move != NameColors.STILL) add(slider("Color speed", "How fast the colors move", { d.beamSpeed }, { d.beamSpeed = it }, 25, 300, 5, "%"))
        add(sub("Size"))
        add(slider("Beam thickness", "In hundredths of a block", { d.beamWidth }, { d.beamWidth = it }, 1, 60, 1, ""))
        add(slider("Glow", "Light around the beam", { d.beamGlow }, { d.beamGlow = it }, 0, 100, 5, "%"))
        add(slider("Beam opacity", "How solid the beam is", { d.beamOpacity }, { d.beamOpacity = it }, 10, 100, 5, "%"))
        add(sub("Time and end"))
        add(slider("Time", "How long each beam stays", { d.beamTimeMs }, { d.beamTimeMs = it }, 100, 3000, 50, " ms"))
        add(cells("Goodbye", { BEAM_ENDS[d.beamEnd.coerceIn(0, 3)].second }, BEAM_ENDS.map { it.first }, 44, { d.beamEnd == it }) { d.beamEnd = it })
        add(toggle(tBeamHit))
        add(sub("Which beams"))
        add(cycle("Change the beams of", "The other beams stay as always", { if (d.beamWhose == 0) "Everyone" else "Only me" }, { d.beamWhose = 1 - d.beamWhose.coerceIn(0, 1) }))
        add(toggle(tBeamHide))
        add(button("Try it in the world", "Closes the menu and shoots a beam where you look. Nothing is sent to the server") { onClose(); MageBeam.test() })
    }

    /** The beam from side to side, with its real colors, shape and glow. */
    private fun drawBeamPreview(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int) {
        val d = AddonsConfig.data
        ctx.fill(x, y, x + w, y + h, 0xFF07090C.toInt())
        ctx.enableScissor(x, y, x + w, y + h)
        val seconds = System.nanoTime() / 1e9
        val blocks = 6.0
        val px = w / blocks // pixels in a block
        val mid = y + h / 2.0
        val half = max(0.5, d.beamWidth / 200.0 * px)
        // The same goodbye as in the world, over and over
        val cycle = d.beamTimeMs + 500.0
        val age = (System.currentTimeMillis() % cycle.toLong()) / d.beamTimeMs.toDouble()
        val going = min(1.0, (1 - age) / 0.6)
        if (age < 1) for (i in 0 until w step 2) {
            val p = i / w.toDouble()
            if (d.beamEnd == 2 && p < 1 - going) continue
            val c = MageBeam.colorAt(p, seconds)
            val at = mid - MageBeam.offset(p, blocks, seconds, 0).second * px
            val alpha = d.beamOpacity / 100.0 * MageBeam.strength(p, blocks, seconds) * (if (d.beamEnd == 0) going else 1.0)
            val r = half * (if (d.beamEnd == 1) going else 1.0)
            fun bar(size: Double, a: Double) {
                val top = (at - size).roundToInt()
                ctx.fill(x + i, top, x + i + 2, max(top + 1, (at + size).roundToInt()), ((a * 255).toInt().coerceIn(0, 255) shl 24) or c)
            }
            if (d.beamGlow > 0) for (layer in 3 downTo 1) bar(r * (1 + layer * 1.1) + layer, alpha * d.beamGlow / 100.0 * 0.42 / layer)
            bar(r, alpha)
        }
        ctx.disableScissor()
    }

    private var capeNote = ""
    private var capeNoteUntil = 0L

    private fun addCapes(files: List<java.nio.file.Path>) {
        capeNote = CustomCape.add(files)
        capeNoteUntil = if (capeNote.isEmpty()) 0L else System.currentTimeMillis() + 5000
        // The first thing a new picture needs, unless you closed the menu while you looked for it
        if (capeNote.isEmpty() && Minecraft.getInstance().gui.screen() === this) editCape(added = true)
    }

    private fun chooseCape() = FileDialog.open("Choose a cape", CustomCape.folder) { addCapes(listOf(it)) }

    private fun editCape(added: Boolean = false) {
        AddonsConfig.data.customCape = true
        Minecraft.getInstance().gui.setScreen(CapeEditor(this, added))
    }

    /** A file dropped on the menu is a cape: goes to its folder and you see it on. */
    override fun onFilesDrop(files: List<java.nio.file.Path>) {
        searchText = ""
        scroll = 0
        cat = Cat.VISUAL
        AddonsConfig.data.guiLastCategory = cat.name
        AddonsConfig.data.guiFeatures[cat.name] = CAPE_FOLDER
        addCapes(files)
    }

    /** The feature you are in, if it has a preview: it goes in the panel on the right. */
    private fun look(): String? {
        if (searchText.isNotBlank()) return null
        return opened().takeIf { it in LOOKS }
    }

    /** Degrees the player was turned by dragging, added to the side each folder shows. */
    private var turned = 0f
    private var turnFrom: IntArray? = null
    private var dollBox = intArrayOf(0, 0, 0, 0)

    /**
     * Your player, with the name over it, and how it looks in the chat and in the tab list. It gets smaller to leave
     * [below] pixels for the text under it. Returns the height used.
     */
    private fun drawLook(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, look: String, below: Int): Int {
        if (look.startsWith("BOSSES/")) {
            dollBox = intArrayOf(0, 0, 0, 0)
            return drawDemo(ctx, x, y, w, h, look.endsWith(MELODY_FOLDER))
        }
        if (look.endsWith(BEAM_FOLDER)) {
            dollBox = intArrayOf(0, 0, 0, 0)
            drawBeamPreview(ctx, x + 10, y + 10, w - 20, 70)
            return 88
        }
        val size = look.endsWith(SIZE_FOLDER)
        val cape = size || look.endsWith(CAPE_FOLDER)
        turnFrom?.let { turned = it[1] + (curMx - it[0]) * 1.4f }
        val angle = ease("doll", if (cape && !size) 212f else 23f, 10f) + turned
        val used = 32 + (if (cape) 0 else 54)
        val room = ease("doll room", (h - used - max(below, 42)).coerceIn(50, 200).toFloat(), 10f).roundToInt()
        val d = AddonsConfig.data
        fun name(on: Boolean): Component = if (d.customName && on) CustomName.component() else Component.literal(CustomName.realName)

        val tag = name(d.nameOverHead)
        val zoom = min(1.35f, (w - 14f) / fnt.width(tag))
        ctx.pose().pushMatrix()
        ctx.pose().translate(x + w / 2f, y + 9f)
        ctx.pose().scale(zoom, zoom)
        val half = fnt.width(tag) / 2
        ctx.fill(-half - 2, -2, half + 2, 9, 0x60000000)
        ctx.text(fnt, tag, -half, 0, C.WHITE, false)
        ctx.pose().popMatrix()

        dollBox = intArrayOf(x + 1, y + 26, w - 1, room)
        if (!PlayerPreview.draw(ctx, x + 4, y + 26, w - 8, room, k, angle, size)) ctx.text(fnt, "Join a world to see it", x + 10, y + 40, C.FAINT, sh)
        if (size && d.ownSize) {
            // How tall you normally are, to compare
            val zoom = 1f / max(1f, max(OwnSize.height, OwnSize.width * 0.6f))
            val normal = y + 26 + room - (room * 0.96f * zoom).roundToInt()
            var dx = x + 10
            while (dx < x + w - 10) { ctx.fill(dx, normal, dx + 3, normal + 1, C.MUTED); dx += 6 }
        }
        var ly = y + 26 + room + 6
        if (cape) return ly - y
        for ((label, on) in listOf("Chat" to d.nameInChat, "Tab" to d.nameInTab)) {
            ctx.text(fnt, label, x + 10, ly, C.MUTED, sh)
            ly += 10
            ctx.fill(x + 10, ly, x + w - 10, ly + 12, 0x80000000.toInt())
            ctx.enableScissor(x + 10, ly, x + w - 10, ly + 12)
            val line = Component.literal(if (label == "Chat") "§b[MVP§c+§b] " else "§8[§b312§8] ").append(name(on).copy().withStyle { s -> if (s.color == null) s.withColor(net.minecraft.ChatFormatting.AQUA) else s })
            if (label == "Chat") line.append(Component.literal("§f: gg"))
            ctx.text(fnt, line, x + 12, ly + 2, C.WHITE, true)
            ctx.disableScissor()
            ly += 17
        }
        return ly - y
    }

    // ───────────────────────── Render ─────────────────────────
    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {
        // Nothing: the game behind is not darkened or blurred, only the menu itself is (more or less) translucent
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        super.extractRenderState(context, mouseX, mouseY, delta)
        val scale = k
        context.pose().pushMatrix()
        context.pose().scale(scale, scale)
        draw(context, (mouseX / scale).toInt(), (mouseY / scale).toInt())
        context.pose().popMatrix()
    }

    private fun draw(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val nowNs = System.nanoTime()
        frameDt = if (lastFrameNs == 0L) 0f else ((nowNs - lastFrameNs) / 1e9f).coerceIn(0f, 0.1f)
        lastFrameNs = nowNs
        curMx = mouseX
        curMy = mouseY
        hoverDesc = ""
        hoverLabel = ""
        drawnFields.clear()
        dragSlider?.invoke(mouseX)
        winDrag?.let { g ->
            // Keep the offset inside the screen, so the menu can't get lost off the edge
            val maxX = ((vw - pw) / 2).coerceAtLeast(0)
            val maxY = ((vh - ph) / 2).coerceAtLeast(0)
            AddonsConfig.data.guiOffX = (mouseX - g[0]).coerceIn(-maxX, maxX)
            AddonsConfig.data.guiOffY = (mouseY - g[1]).coerceIn(-maxY, maxY)
        }

        val x = px
        val y = py + openShift
        // frame: one panel, a hairline under the tabs
        context.fill(x - 1, y - 1, x + pw + 1, y + ph + 1, C.LINE)
        context.fill(x, y, x + pw, y + ph, C.BG)
        context.fill(x, y + topH, x + pw, y + topH + 1, C.LINE)

        // header: wordmark, version, Edit HUD, search
        spaced(context, "TRIPLE", x + 10, y + 7, C.TEXT)
        val ax = x + 10 + spacedWidth("TRIPLE") + 1
        spaced(context, "ADDONS", ax, y + 7, C.ACCENT)
        if (version.isNotEmpty()) context.text(fnt, version, ax + spacedWidth("ADDONS") + 6, y + 7, C.FAINT, sh)
        val sw = 120
        val sx = x + pw - sw - 8
        drawBox(context, sx, y + 3, sw, 16, searchField.focused)
        searchField.draw(context, sx, y + 1, sw, 20, curMx, C.TEXT, "Search  (Ctrl + F)")
        drawnFields.add(searchField)
        val hl = "EDIT HUD"
        val hw = spacedWidth(hl) + 12
        val hx = sx - hw - 6
        hudButton = intArrayOf(hx, y + 3, hw, 16)
        val hudHover = inside(mouseX, mouseY, hx, y + 3, hw, 16)
        val hh = ease("hudbtn", if (hudHover) 1f else 0f)
        context.fill(hx, y + 3, hx + hw, y + 19, C.LINE)
        context.fill(hx + 1, y + 4, hx + hw - 1, y + 18, blend(C.BOX, C.SELECTED, hh))
        spaced(context, hl, hx + 6, y + 7, if (hudHover) C.TEXT else C.MUTED)
        if (hudHover) { hoverLabel = "Edit HUD"; hoverDesc = "Move and resize your HUD" }

        // tabs
        val searching = searchText.isNotBlank()
        var tx = x + 10
        val ty = y + headH + 1
        tabRects.clear()
        // Gap between tabs: 14 px, less when the menu is narrow so they all fit
        val tabsW = Cat.entries.sumOf { spacedWidth(it.label.uppercase()) }
        val gap = ((pw - 20 - tabsW) / (Cat.entries.size - 1)).coerceIn(6, 14)
        for (c in Cat.entries) {
            val label = c.label.uppercase()
            val w = spacedWidth(label)
            tabRects[c] = intArrayOf(tx - 5, ty, w + 10, tabsH - 1)
            val selected = c == cat && !searching
            val hover = inside(mouseX, mouseY, tx - 5, ty, w + 10, tabsH - 1)
            val hv = ease("tab:${c.name}", if (hover && !selected) 1f else 0f)
            if (AddonsConfig.data.guiTabStyle == 1 && selected) context.fill(tx - 5, ty, tx + w + 5, ty + tabsH - 1, C.SELECTED)
            else if (hv > 0.01f) context.fill(tx - 5, ty, tx + w + 5, ty + tabsH - 1, alpha(C.HOVER_ROW, hv))
            spaced(context, label, tx, ty + 5, if (selected) C.WHITE else if (hover) C.TEXT else C.MUTED)
            tx += w + gap
        }
        // the underline slides to the selected tab
        tabRects[cat]?.let { r ->
            val ux = ease("ulx", r[0] + 5f, 18f)
            val uw = ease("ulw", r[2] - 10f, 18f)
            val a = ease("ula", if (searching) 0f else 1f)
            if (AddonsConfig.data.guiTabStyle == 0 && a > 0.01f) {
                context.fill(ux.roundToInt(), ty + tabsH - 2, (ux + uw).roundToInt(), ty + tabsH, alpha(C.ACCENT, a))
            }
        }

        // content (slides in a little when you change tab or feature)
        if (listW > 0) drawList(context, mouseX, mouseY)
        val rows = shownRows()
        val total = rows.sumOf { it.item.h } + 4
        scroll = scroll.coerceIn(0, max(0, total - viewH))
        val shift = ((1f - progress(tabSwitchedAt, 160f)) * 10f).roundToInt()
        context.enableScissor(cx - 2, viewTop, cx + cw + 2, viewBottom)
        for (r in place(rows)) {
            val item = r.item
            if (r.y + item.h <= viewTop || r.y >= viewBottom) continue
            val over = item.label.isNotEmpty() && inside(mouseX, mouseY, cx, r.y, cw, item.h) && mouseY in viewTop until viewBottom
            if (over) { hoverLabel = item.label; if (item.desc.isNotEmpty()) hoverDesc = item.desc }
            val hv = ease("row:${r.id}", if (over) 1f else 0f, 22f)
            if (hv > 0.01f) context.fill(cx, r.y, cx + cw, r.y + item.h, alpha(C.HOVER_ROW, hv))
            item.draw(context, cx + shift, r.y, cw - shift)
        }
        context.disableScissor()

        if (total > viewH) {
            val barH = max(14, viewH * viewH / total)
            val barY = viewTop + ((viewH - barH) * (scroll.toFloat() / (total - viewH))).roundToInt()
            val bx = cx + cw + 3
            context.fill(bx, viewTop, bx + 2, viewBottom, C.BOX)
            context.fill(bx, barY, bx + 2, barY + barH, C.SCROLL)
        }

        if (detailW > 0) drawDetail(context, x + pw - 10 - detailW, viewTop, detailW, viewBottom - viewTop, searching)
        else {
            // No detail panel: the description as a small tooltip, once the mouse rests on a row
            val now = System.currentTimeMillis()
            if (hoverDesc != tipText) { tipText = hoverDesc; tipSince = now }
            if (hoverDesc.isNotEmpty() && now - tipSince >= 450) drawTooltip(context, hoverDesc, mouseX, mouseY)
        }
    }

    /** Right panel: what the option under the mouse does (it fades between options). */
    private fun drawDetail(ctx: GuiGraphicsExtractor, x: Int, y: Int, w: Int, h: Int, searching: Boolean) {
        ctx.fill(x, y, x + w, y + h, C.SIDE)
        ctx.fill(x, y, x + 1, y + h, C.LINE)
        val key = hoverLabel + "|" + hoverDesc
        if (key != detailKey) { detailKey = key; detailAt = System.nanoTime() }
        val f = progress(detailAt, 140f)
        val dy = ((1f - f) * 4f).roundToInt()
        var ly = y + 10 + dy
        val look = look()
        val hovering = hoverLabel.isNotEmpty() || hoverDesc.isNotEmpty()
        if (look != null || hovering) {
            val title = wrap(if (hovering) hoverLabel else look!!.substringAfter('/'), w - 20)
            val text = wrap(if (hovering) hoverDesc else lookText(look!!), w - 20)
            val textH = title.size * 10 + (if (title.isEmpty()) 0 else 9) + text.size * 10
            if (look != null) {
                val top = y + drawLook(ctx, x, y, w, h, look, textH + 13)
                ctx.fill(x + 10, top, x + w - 10, top + 1, C.LINE)
                ly = top + 7 + dy
            }
            ctx.enableScissor(x + 1, ly - 1, x + w, y + h - 2)
            ly -= textScroll(textH - (y + h - 4 - ly))
            title.forEach { ctx.text(fnt, it, x + 10, ly, C.WHITE, sh); ly += 10 }
            if (title.isNotEmpty()) {
                ctx.fill(x + 10, ly + 2, x + 30, ly + 3, C.ACCENT)
                ly += 9
            }
            text.forEach { ctx.text(fnt, it, x + 10, ly, C.MUTED, sh); ly += 10 }
            ctx.disableScissor()
        } else {
            val title = if (searching) "Search" else cat.label
            ctx.text(fnt, title, x + 10, ly, C.WHITE, sh)
            ly += 12
            val n = if (searching) shownRows().count { it.item.searchable } else items(cat).count { it.searchable }
            ctx.text(fnt, if (n == 1) "1 option" else "$n options", x + 10, ly, C.MUTED, sh)
            ly += 20
            for (hint in listOf("Hover an option to see", "what it does.", "", "The arrow keys change", "the tab and the feature.", "", "Right click a value", "to step back.", "", "Drag the top bar", "to move the menu.")) {
                if (hint.isNotEmpty()) ctx.text(fnt, hint, x + 10, ly, C.FAINT, sh)
                ly += 10
            }
        }
    }

    private var detailKey = ""
    private var detailAt = 0L

    /** What the look of a folder is about, while the mouse isn't on an option. */
    private fun lookText(look: String): String {
        val b = CustomCape.showing
        return when {
            look.endsWith(TERMINALS_FOLDER) -> "It works: click it to try. The arrows change the terminal"
            look.endsWith(MELODY_FOLDER) -> "It works: click the button when the light is between the arrows, and the message changes"
            look.endsWith(BEAM_FOLDER) -> "How it looks from the side, 6 blocks of it"
            look.endsWith(SIZE_FOLDER) -> "The line is your normal height. Drag your player to turn it"
            look.endsWith(NAME_FOLDER) -> "The others see your real name with these colors, if you share them. Drag your player to turn it"
            b == null || !AddonsConfig.data.customCape -> "Drag your player to turn it"
            b.frames.size > 1 -> "${b.sourceW}x${b.sourceH}, ${b.frames.size} frames. Drag to turn it"
            else -> "${b.sourceW}x${b.sourceH}. Drag to turn it"
        }
    }

    /** A text with [over] pixels too many goes up slowly, waits at the end and starts again. */
    private fun textScroll(over: Int): Int {
        if (over <= 0) return 0
        val wait = 1.5f
        val speed = 12f
        val seconds = (System.nanoTime() - detailAt) / 1e9f % (over / speed + wait * 2)
        return ((seconds - wait) * speed).roundToInt().coerceIn(0, over)
    }

    private fun wrap(text: String, maxW: Int) = ProfitArt.wrap(text, maxW)

    private fun alpha(c: Int, f: Float): Int = ((((c ushr 24) * f).toInt().coerceIn(0, 255)) shl 24) or (c and 0xFFFFFF)

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(sh: Int) = (((a ushr sh) and 0xFF) + ((((b ushr sh) and 0xFF) - ((a ushr sh) and 0xFF)) * t)).toInt().coerceIn(0, 255)
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private var tipText = ""
    private var tipSince = 0L

    private fun drawTooltip(context: GuiGraphicsExtractor, text: String, mx: Int, my: Int) {
        val maxW = 200
        val lines = ArrayList<String>()
        var cur = ""
        for (word in text.split(' ')) {
            val next = if (cur.isEmpty()) word else "$cur $word"
            if (fnt.width(next) > maxW && cur.isNotEmpty()) { lines.add(cur); cur = word } else cur = next
        }
        if (cur.isNotEmpty()) lines.add(cur)
        val w = lines.maxOf { fnt.width(it) } + 8
        val h = lines.size * 10 + 5
        var tx = mx + 10
        var ty = my + 12
        if (tx + w > vw - 2) tx = mx - w - 6
        if (ty + h > vh - 2) ty = my - h - 4
        context.fill(tx - 1, ty - 1, tx + w + 1, ty + h + 1, C.LINE)
        context.fill(tx, ty, tx + w, ty + h, 0xF0101114.toInt())
        lines.forEachIndexed { i, l -> context.text(fnt, l, tx + 4, ty + 3 + i * 10, C.TEXT, sh) }
    }

    // ───────────────────────── Input ─────────────────────────
    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        val b = click.button()
        if ((b == InputCompat.MOUSE_BUTTON_LEFT || b == InputCompat.MOUSE_BUTTON_RIGHT) && handleClick((click.x / k).toInt(), (click.y / k).toInt(), b)) return true
        return super.mouseClicked(click, doubled)
    }

    private fun handleClick(mx: Int, my: Int, button: Int): Boolean {
        val x = px
        val y = py + openShift
        val inView = mx in cx - 2 until cx + cw + 2 && my in viewTop until viewBottom

        // Text fields: every drawn field gets the click (the others lose the focus). The search box is outside the view.
        var onField = false
        if (button == InputCompat.MOUSE_BUTTON_LEFT) {
            allFields.forEach { f ->
                val visible = f in drawnFields && (f === searchField || inView)
                if (f.mouseClicked(if (visible) mx else -10000, my, InputCompat.MOUSE_BUTTON_LEFT)) onField = true
            }
        }
        if (onField) return true

        if (button == InputCompat.MOUSE_BUTTON_LEFT && inside(mx, my, hudButton[0], hudButton[1], hudButton[2], hudButton[3])) {
            Minecraft.getInstance().gui.setScreen(HudEditorScreen(this))
            return true
        }
        for ((c, r) in tabRects) {
            if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                openTab(c)
                return true
            }
        }
        // Header (outside the search box and the button): drag the menu around
        if (button == InputCompat.MOUSE_BUTTON_LEFT && inside(mx, my, x, y, pw, headH)) {
            winDrag = intArrayOf(mx - AddonsConfig.data.guiOffX, my - AddonsConfig.data.guiOffY)
            return true
        }

        if (clickList(mx, my)) return true
        if (clickDemo(mx, my, button)) return true
        if (look() != null && detailW > 0 && inside(mx, my, dollBox[0], dollBox[1], dollBox[2], dollBox[3])) {
            turnFrom = intArrayOf(mx, turned.roundToInt())
            return true
        }

        if (!inView) return false

        for (r in place(shownRows())) {
            if (my < r.y || my >= r.y + r.item.h) continue
            if (r.item.click(mx, my, cx, r.y, cw, button)) return true
        }
        return false
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        allFields.forEach { it.mouseReleased() }
        turnFrom = null
        if (winDrag != null) {
            winDrag = null
            AddonsConfig.save()
        }
        if (dragSlider != null || dragPicker != null) {
            dragSlider = null
            dragPicker = null
            dragMode = 0
            AddonsConfig.save()
        }
        return super.mouseReleased(click)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        if ((mouseX / k).toInt() in cx until cx + cw + 8 && (mouseY / k).toInt() in viewTop until viewBottom) {
            scroll -= (verticalAmount * 16).toInt()
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        listening?.let { mapping ->
            Keybinds.bind(mapping, if (event.key == InputCompat.KEY_ESCAPE) null else event)
            listening = null
            return true
        }
        if (event.hasControlDown() && event.key == InputCompat.KEY_F) {
            allFields.forEach { if (it !== searchField) it.unfocus() }
            searchField.focusAll()
            return true
        }
        if (event.key == InputCompat.KEY_ESCAPE && searchText.isNotEmpty()) {
            // The first Esc goes back to where you were, the next one closes the menu
            searchText = ""
            searchField.unfocus()
            scroll = 0
            return true
        }
        allFields.forEach { if (it.keyPressed(event)) return true }
        if (searchText.isBlank() && allFields.none { it.focused }) {
            when (event.key) {
                InputCompat.KEY_UP -> { stepFeature(-1); return true }
                InputCompat.KEY_DOWN -> { stepFeature(1); return true }
                InputCompat.KEY_LEFT -> { openTab(Cat.entries[Math.floorMod(cat.ordinal - 1, Cat.entries.size)]); return true }
                InputCompat.KEY_RIGHT -> { openTab(Cat.entries[(cat.ordinal + 1) % Cat.entries.size]); return true }
            }
        }
        return super.keyPressed(event)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        allFields.forEach { if (it.charTyped(event)) return true }
        return super.charTyped(event)
    }

    override fun removed() {
        CustomName.menuClosed()
        super.removed()
    }

    override fun onClose() {
        AddonsConfig.save()
        super.onClose()
        SharedLooks.askAfterMenu()
    }

    // ───────────────────────── Helpers ─────────────────────────
    private fun submit() {
        val name = nameText.trim()
        if (name.isEmpty()) return
        when (AddonsConfig.add(name, reasonText.trim())) {
            AddResult.ADDED -> { setStatus("$name added", C.OK); nameText = ""; reasonText = "" }
            AddResult.ALREADY_THERE -> setStatus("$name is already on the list", C.DANGER)
            AddResult.INVALID_NAME -> setStatus("Invalid name", C.DANGER)
        }
    }

    private fun setStatus(text: String, color: Int) {
        status = text
        statusColor = color
        statusUntil = System.currentTimeMillis() + 3000
    }

    private fun fit(text: String, maxW: Int): String {
        if (maxW <= 0) return ""
        if (fnt.width(text) <= maxW) return text
        var t = text
        while (t.isNotEmpty() && fnt.width("$t…") > maxW) t = t.dropLast(1)
        return if (t.isEmpty()) "" else "$t…"
    }

    /** Text shadow, from Settings > Interface. */
    private val sh get() = AddonsConfig.data.guiTextShadow

    private fun inside(mx: Int, my: Int, x: Int, y: Int, w: Int, h: Int) = mx >= x && mx < x + w && my >= y && my < y + h

    companion object {
        /** The next time the menu opens, it does it in this feature. */
        fun show(category: String, folder: String) {
            AddonsConfig.data.guiLastCategory = category
            AddonsConfig.data.guiFeatures[category] = folder
        }

        /** The next time the menu opens, it does it with the blacklist that is copied, to add it. */
        fun importBlacklist() {
            show("PARTY", BLACKLIST_FOLDER)
            importNext = true
        }

        private var importNext = false
        const val BLACKLIST_FOLDER = "Blacklist"
        const val REVIEW_FOLDER = "Capes to approve"
        private val STAR_STYLES = arrayOf("Outline", "Box", "Outline + box")
        private val STAR_TRACERS = arrayOf("Off", "Nearest", "All")
        /** The feature each tab opens on the first time. */
        private val FIRST = mapOf(
            Cat.PARTY to "Auto-kick", Cat.CLEAR to "Score", Cat.BOSSES to "F4 Thorn", Cat.ITEMS to "Spirit Leap",
            Cat.LOOT to "Catacombs profit", Cat.MAP to "Dungeon map", Cat.VISUAL to NAME_FOLDER, Cat.SETTINGS to "Interface",
        )
        private const val PALETTE_H = 78
        private const val NAME_FOLDER = "Your name"
        const val CAPE_FOLDER = "Your cape"
        private const val SIZE_FOLDER = "Your size"
        private const val SHARE_FOLDER = "Other players"
        private const val BEAM_FOLDER = "Mage beam"
        private val LOOKS = listOf(NAME_FOLDER, CAPE_FOLDER, SIZE_FOLDER, BEAM_FOLDER).map { "VISUAL/$it" } + listOf(TERMINALS_FOLDER, MELODY_FOLDER).map { "BOSSES/$it" }
        private const val TERMINALS_FOLDER = "Terminals"
        private const val MELODY_FOLDER = "Melody message"
        private const val LOOKS_ROW = 4
        private const val LOOK_H = 36
        private val AHEAD = listOf(1, 2, 3, 4, 99)
        private val WORD = Regex("\\{\\w+}")
        private const val MIN_RANGE = 5
        private const val MAX_RANGE = 100
    }
}
