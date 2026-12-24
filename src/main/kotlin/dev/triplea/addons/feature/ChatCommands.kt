package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.data.RunStore
import dev.triplea.addons.dungeon.DungeonFloor
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.PersonalBests
import dev.triplea.addons.event.ChatEvent
import dev.triplea.addons.event.Events
import dev.triplea.addons.event.WorldChangeEvent
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.CommandQueue
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.Party
import dev.triplea.addons.util.PingProbe
import dev.triplea.addons.util.Popup
import dev.triplea.addons.util.ServerClock
import dev.triplea.addons.util.stripCodes
import net.minecraft.client.Minecraft
import java.util.Locale

/**
 * Commands that you and your party write in the chat ("!warp", "!f7", "!ping"). The ones that need the party leader
 * only do something when you are the leader.
 */
object ChatCommands {

    enum class Channel(val reply: String) { PARTY("pc "), GUILD("gc "), COOP("cc "), PRIVATE("msg ") }

    enum class Kind { LEADER, INFO, RUNS }

    const val OFF = 0
    const val ONLY_YOU = 1
    const val EVERYONE = 2

    /** One command. [who] is who can use it at first, [names] what can be written after the "!". */
    class Command(
        val id: String,
        val kind: Kind,
        val label: String,
        val desc: String,
        val who: Int,
        vararg val names: String,
    )

    val COMMANDS = listOf(
        Command("warp", Kind.LEADER, "!warp", "Warps the party to you", EVERYONE, "warp", "w"),
        Command("floor", Kind.LEADER, "!f7, !m7, !t5", "Starts that floor, or that Kuudra tier with !t1 to !t5", EVERYONE),
        Command("requeue", Kind.LEADER, "!rq", "Starts the same floor again", EVERYONE, "rq", "requeue"),
        Command("allinvite", Kind.LEADER, "!allinvite", "Lets everyone invite, or only you again. Short: !ai", EVERYONE, "allinvite", "allinv", "ai"),
        Command("invite", Kind.LEADER, "!inv name", "Invites that player", EVERYONE, "inv", "invite"),
        Command("reinvite", Kind.LEADER, "!reinv", "Invites whoever wrote it again as soon as they leave", EVERYONE, "reinv", "reinvite"),
        Command("transfer", Kind.LEADER, "!pt", "Gives the party to whoever wrote it, or to a name", ONLY_YOU, "pt", "ptme", "transfer"),
        Command("kick", Kind.LEADER, "!k name", "Kicks that player. The start of the name is enough. Also: !kick", ONLY_YOU, "k", "kick"),
        Command("kickoffline", Kind.LEADER, "!ko", "Kicks the players who are offline", ONLY_YOU, "ko", "kickoffline"),
        Command("promote", Kind.LEADER, "!promote name", "Makes that player a moderator, and a moderator the leader", ONLY_YOU, "promote"),
        Command("demote", Kind.LEADER, "!demote name", "Takes the moderator role away", ONLY_YOU, "demote"),
        Command("ping", Kind.INFO, "!ping", "Your ping", EVERYONE, "ping"),
        Command("tps", Kind.INFO, "!tps", "Ticks per second of your server", EVERYONE, "tps"),
        Command("fps", Kind.INFO, "!fps", "Your FPS", EVERYONE, "fps"),
        Command("coords", Kind.INFO, "!coords", "Where you are", EVERYONE, "coords", "cords", "co"),
        Command("pb", Kind.RUNS, "!pb f7", "Your best time on a floor, and the one you would get with all your best splits", EVERYONE, "pb"),
        Command("today", Kind.RUNS, "!today", "The runs you have done today and their average time", EVERYONE, "today"),
        Command("duo", Kind.RUNS, "!duo", "The runs you have done with whoever wrote it, or with a name", EVERYONE, "duo"),
    )

    private val byName = HashMap<String, Command>().apply { COMMANDS.forEach { c -> c.names.forEach { put(it, c) } } }
    private val floorCommand = COMMANDS.first { it.id == "floor" }

    class Message(val channel: Channel, val sender: String, val text: String)

    private const val RANK = "(?:\\[[^]]*] ?)?"
    private val channels = listOf(
        Channel.PARTY to Regex("^Party > $RANK(\\w{1,16})(?: \\S{1,2})?: ?(.+)$"),
        Channel.GUILD to Regex("^Guild > $RANK(\\w{1,16})(?: \\[[^]]*])?: ?(.+)$"),
        Channel.COOP to Regex("^Co-op > $RANK(\\w{1,16})(?: \\S{1,2})?: ?(.+)$"),
        Channel.PRIVATE to Regex("^From $RANK(\\w{1,16}): ?(.+)$"),
    )

    /** Who wrote a chat line and where, or null when it isn't one of these chats. */
    fun read(line: String): Message? = channels.firstNotNullOfOrNull { (channel, regex) ->
        regex.matchEntire(line)?.let { Message(channel, it.groupValues[1], it.groupValues[2].trim()) }
    }

    private val instance = Regex("^([fmt])([0-7])$")
    private val floorNames = listOf("ENTRANCE", "FLOOR_ONE", "FLOOR_TWO", "FLOOR_THREE", "FLOOR_FOUR", "FLOOR_FIVE", "FLOOR_SIX", "FLOOR_SEVEN")
    private val kuudraTiers = listOf("NORMAL", "HOT", "BURNING", "FIERY", "INFERNAL")

    /** "f7" -> CATACOMBS_FLOOR_SEVEN, "m4" -> MASTER_CATACOMBS_FLOOR_FOUR, "t5" -> KUUDRA_INFERNAL. Null if there is no such place. */
    fun instanceOf(word: String): String? {
        val (kind, number) = instance.matchEntire(word)?.destructured ?: return null
        val n = number.toInt()
        return when (kind) {
            "f" -> "CATACOMBS_" + floorNames[n]
            "m" -> if (n == 0) null else "MASTER_CATACOMBS_" + floorNames[n]
            else -> kuudraTiers.getOrNull(n - 1)?.let { "KUUDRA_$it" }
        }
    }

    fun whoCan(c: Command): Int = AddonsConfig.data.chatCommandWho[c.id] ?: c.who
    fun setWho(c: Command, who: Int) { AddonsConfig.data.chatCommandWho[c.id] = who }

    private val playerName = Regex("^\\w{1,16}$")

    /** Players who want a break after this run, with their reason. */
    private val downtime = LinkedHashMap<String, String>()

    /** The run of this world has ended, so a "!dt" is for right now. */
    private var runEnded = false

    /** Players to invite when they leave the party, and until when. */
    private val reinvites = HashMap<String, Long>()

    private val lastUse = HashMap<String, Long>()
    private val answers = ArrayDeque<Long>()

    fun init() {
        Events.on<ChatEvent> { onChat(it.text) }
        Events.on<WorldChangeEvent> { runEnded = false; downtimeAsked = false }
        Party.onLeave { name ->
            downtime.keys.removeIf { it.equals(name, ignoreCase = true) }
            val until = reinvites.remove(name.lowercase()) ?: return@onLeave
            if (System.currentTimeMillis() < until) CommandQueue.add("party invite $name", 20)
        }
    }

    private fun self() = Minecraft.getInstance().user.name
    private fun isSelf(name: String) = name.equals(self(), ignoreCase = true)

    private fun onChat(line: String) {
        if (DungeonRun.isRunEnd(line)) return onRunEnd()
        val d = AddonsConfig.data
        if (!d.chatCommands) return
        val msg = read(line) ?: return
        if (msg.text.length < 2 || msg.text[0] != '!') return
        val on = when (msg.channel) {
            Channel.PARTY -> d.chatCommandsParty
            Channel.GUILD -> d.chatCommandsGuild
            Channel.COOP -> d.chatCommandsCoop
            Channel.PRIVATE -> d.chatCommandsPrivate
        }
        if (!on || AddonsConfig.isBlacklisted(msg.sender)) return
        handle(msg)
    }

    private fun handle(msg: Message) {
        val words = msg.text.drop(1).trim().split(Regex("\\s+"))
        val word = words[0].lowercase()
        val arg = words.getOrNull(1)

        if (word == "dt" || word == "downtime" || word == "undt" || word == "undowntime") {
            if (msg.channel == Channel.PARTY && AddonsConfig.data.chatDowntime) onDowntime(msg.sender, !word.startsWith("un"), words.drop(1).joinToString(" "))
            return
        }
        if (msg.channel == Channel.PRIVATE && (word == "inv" || word == "invite")) return onInviteRequest(msg.sender)
        if (word == "help") {
            if (allowed(msg.sender)) reply(msg, help(msg))
            return
        }

        val place = instanceOf(word)
        val command = if (place != null) floorCommand else byName[word] ?: return
        when (whoCan(command)) {
            OFF -> return
            ONLY_YOU -> if (!isSelf(msg.sender)) return
        }
        if (command.kind == Kind.LEADER && (msg.channel != Channel.PARTY || !Party.mayLead())) return
        if (!allowed(msg.sender, answer = command.kind != Kind.LEADER)) return

        when (command.id) {
            "warp" -> send("party warp")
            "floor" -> send("joininstance $place")
            "requeue" -> send("instancerequeue")
            "allinvite" -> send("party settings allinvite")
            "invite" -> arg?.takeIf(playerName::matches)?.let { send("party invite $it") }
            "reinvite" -> if (!isSelf(msg.sender)) {
                reinvites[msg.sender.lowercase()] = System.currentTimeMillis() + REINVITE_MS
                Chat.info("§f${msg.sender}§7 gets a new invite when they leave")
            }
            "transfer" -> target(arg ?: msg.sender)?.let { send("party transfer $it") }
            "kick" -> arg?.let(::target)?.let { send("party kick $it") }
            "kickoffline" -> send("party kickoffline")
            "promote" -> arg?.let(::target)?.let { send("party promote $it") }
            "demote" -> arg?.let(::target)?.let { send("party demote $it") }

            "ping" -> PingProbe.measure { reply(msg, "Ping: " + if (it == null) "unknown" else "$it ms") }
            "tps" -> reply(msg, "TPS: " + (ServerClock.tps()?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "not measured yet"))
            "fps" -> reply(msg, "FPS: ${Minecraft.getInstance().fps}")
            "coords" -> Minecraft.getInstance().player?.let { reply(msg, "x: ${it.blockX}, y: ${it.blockY}, z: ${it.blockZ}") }

            "pb" -> later(msg) { pb(arg) }
            "today" -> later(msg) { ChatAnswers.today(RunStore.allRuns(), System.currentTimeMillis()) }
            "duo" -> duo(msg, arg)
        }
    }

    /**
     * Someone writing the same thing over and over can't make you fill the chat. The party commands ([answer] false)
     * only count for the time between two of the same player.
     */
    private fun allowed(sender: String, answer: Boolean = true): Boolean {
        if (isSelf(sender)) return true
        val now = System.currentTimeMillis()
        if (now - (lastUse[sender.lowercase()] ?: 0L) < 1_000) return false
        if (answer) {
            while (answers.isNotEmpty() && now - answers.first() > 10_000) answers.removeFirst()
            if (answers.size >= 6) return false
            answers.addLast(now)
        }
        lastUse[sender.lowercase()] = now
        return true
    }

    /** The player of a party command: the start of a name in the party, or a full name. Never yourself. */
    private fun target(text: String): String? {
        if (!playerName.matches(text)) return null
        val found = Party.tracker.find(text)
        if (found == null && Party.tracker.members.any { it.startsWith(text, ignoreCase = true) }) {
            Chat.info("More than one player in the party starts with §f$text")
            return null
        }
        return (found ?: nearby(text) ?: text).takeIf { !isSelf(it) }
    }

    /** You may have joined the party before starting the game, so nobody is known yet: the only player around whose name starts like that. */
    private fun nearby(start: String): String? = Minecraft.getInstance().level?.players().orEmpty()
        .map { it.gameProfile.name }.distinct().filter { playerName.matches(it) && it.startsWith(start, ignoreCase = true) }.singleOrNull()

    private fun send(command: String) = CommandQueue.add(command, AddonsConfig.data.chatCommandDelay)

    private fun reply(msg: Message, text: String) {
        val to = if (msg.channel == Channel.PRIVATE) msg.channel.reply + msg.sender + " " else msg.channel.reply
        send((to + text).take(MAX_COMMAND))
    }

    private fun help(msg: Message): String {
        val list = COMMANDS.filter { c ->
            (c.kind != Kind.LEADER || msg.channel == Channel.PARTY && Party.mayLead()) &&
                (whoCan(c) == EVERYONE || whoCan(c) == ONLY_YOU && isSelf(msg.sender))
        }.map { c -> if (c === floorCommand) "f7/m7/t5" else c.names[0] }.toMutableList()
        if (msg.channel == Channel.PARTY && AddonsConfig.data.chatDowntime) list.add("dt")
        if (msg.channel == Channel.PRIVATE && AddonsConfig.data.chatInviteRequests > 0) list.add("inv")
        return "Commands: " + list.joinToString(", ")
    }

    /** Reading the saved runs can take a moment the first time, so it isn't done in the game's thread. */
    private fun later(msg: Message, answer: () -> String) {
        Thread({
            val text = try { answer() } catch (e: Exception) { System.err.println("[TripleAddons] Chat command: $e"); return@Thread }
            Minecraft.getInstance().execute { reply(msg, text) }
        }, "TripleAddons-chat").apply { isDaemon = true }.start()
    }

    private fun pb(arg: String?): String {
        val floor = if (arg != null) DungeonFloor.parse(arg) else DungeonState.dungeonFloor
        floor ?: return "Which floor? For example !pb f7"
        val bests = PersonalBests.of(floor.id)
        val ms = bests.pbMs ?: return "No ${floor.id} runs saved"
        val possible = bests.sumOfBest?.takeIf { it < ms }?.let { ", ${DungeonRun.formatTime(it, false)} with my best splits" } ?: ""
        return "${floor.id} PB: ${DungeonRun.formatTime(ms, false)}$possible"
    }

    private fun duo(msg: Message, arg: String?) {
        val name = (arg?.let { Party.tracker.find(it) ?: it } ?: msg.sender).takeIf(playerName::matches) ?: return
        if (isSelf(name)) return
        later(msg) { ChatAnswers.together(RunStore.allRuns(), name) }
    }

    // ───────────────────────── Downtime ─────────────────────────

    private fun onDowntime(sender: String, wants: Boolean, reason: String) {
        if (!wants) {
            if (downtime.remove(sender) != null) Chat.info("§f$sender§7 no longer needs downtime")
            return
        }
        val clean = reason.stripCodes().trim().take(60)
        if (downtime.put(sender, clean) == null) {
            Chat.info("§f$sender§7 needs downtime" + (if (clean.isEmpty()) "" else "§8: §7$clean"))
        }
        if (runEnded) onDowntimeNow()
    }

    private fun onRunEnd() {
        runEnded = true
        if (downtime.isNotEmpty()) onDowntimeNow()
    }

    private fun onDowntimeNow() {
        downtimeAsked = true
        AutoRequeue.cancel("someone needs downtime")
        val names = downtime.keys.joinToString(", ")
        Popup.show("§c§lDowntime", "§7$names", 4_000)
        DungeonQol.playSound(1, 100)
        for ((name, why) in downtime) Chat.info("Downtime: §f$name" + (if (why.isEmpty()) "" else "§8: §7$why"))
        if (AddonsConfig.data.chatDowntimeTell) CommandQueue.add("pc Downtime: $names", 20)
        downtime.clear()
    }

    /** Someone asked for a break after the run of this world. */
    var downtimeAsked = false
        private set

    // ───────────────────────── Private invites ─────────────────────────

    private fun onInviteRequest(sender: String) {
        when (AddonsConfig.data.chatInviteRequests) {
            1 -> {
                if (!allowed(sender)) return
                Chat.clickable("§f$sender§7 wants to join your party. ", Chat.Button("§a[Invite]", "/ta invite $sender", "§7Invite $sender"))
                DungeonQol.playSound(1, 70)
            }
            2 -> if (allowed(sender)) send("party invite $sender")
        }
    }

    private const val REINVITE_MS = 60_000L
    private const val MAX_COMMAND = 250
}
