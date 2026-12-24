package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents

/** What you write in the chat with "o/" or ":cat:" goes out with the face. They are plain characters, so everybody sees them. */
object ChatFaces {

    class Face(val shortcut: String, val text: String)

    val FACES = listOf(
        Face("o/", "( ﾟ◡ﾟ)/"),
        Face("h/", "ヽ(^◇^*)/"),
        Face("<3", "❤"),
        Face(":cat:", "= ＾● ⋏ ●＾ ="),
        Face(":kitty:", "ฅ^•ω•^ฅ"),
        Face(":meow:", "(=^･ω･^=)"),
        Face(":dog:", "(ᵔᴥᵔ)"),
        Face(":bear:", "ʕ•ᴥ•ʔ"),
        Face(":bunny:", "₍ᐢ•ᴗ•ᐢ₎"),
        Face(":puffer:", "<('O')>"),
        Face(":snail:", "@'-'"),
        Face(":sloth:", "(・⊝・)"),
        Face(":cute:", "(✿◠‿◠)"),
        Face(":love:", "(♥‿♥)"),
        Face(":yey:", "ヽ (◕◡◕) ﾉ"),
        Face(":dance:", "♪┏(^o^)┛♪"),
        Face(":dj:", "ヽ(⌐■_■)ノ♬"),
        Face(":dab:", "<o/"),
        Face(":run:", "ᕕ(ᐛ)ᕗ"),
        Face(":fight:", "(ง •_•)ง"),
        Face(":shrug:", "¯\\_(ツ)_/¯"),
        Face(":tableflip:", "(╯°□°）╯︵ ┻━┻"),
        Face(":unflip:", "┬─┬ ノ( ゜-゜ノ)"),
        Face(":gimme:", "༼つ ◕_◕ ༽つ"),
        Face(":wizard:", "('-')⊃━☆ﾟ.*･｡ﾟ"),
        Face(":thinking:", "(0.o?)"),
        Face(":cry:", "ಥ_ಥ"),
        Face(":rly:", "ಠ_ಠ"),
        Face(":totem:", "☉_☉"),
        Face(":star:", "✮"),
        Face(":yes:", "✔"),
        Face(":no:", "✖"),
        Face(":peace:", "✌"),
        Face(":pvp:", "⚔"),
        Face(":snow:", "☃"),
    )

    const val MAX_SHORTCUT = 16
    const val MAX_TEXT = 40

    /** The game disconnects you if a chat message is longer. */
    private const val MAX_MESSAGE = 256

    private val WORD = Regex("\\S+")
    private val CODE = Regex(":[^\\s:]+:")

    /** Commands followed by a message, the ones where a name goes first, and the ones with "chat" first. */
    private val CHATS = setOf("pc", "pchat", "gc", "gchat", "oc", "ochat", "ac", "achat", "cc", "coopchat", "r", "reply", "shout")
    private val CHATS_TO = setOf("msg", "tell", "w", "whisper", "message")
    private val GROUPS = setOf("party", "p", "guild", "g")

    fun init() {
        ClientSendMessageEvents.MODIFY_CHAT.register { if (AddonsConfig.data.chatFaces) replace(it, active()) else it }
        ClientSendMessageEvents.MODIFY_COMMAND.register { if (AddonsConfig.data.chatFaces) command(it, active()) else it }
    }

    fun isOn(face: Face) = face.shortcut !in AddonsConfig.data.chatFacesOff

    fun setOn(face: Face, on: Boolean) {
        if (on) AddonsConfig.data.chatFacesOff.remove(face.shortcut) else AddonsConfig.data.chatFacesOff.add(face.shortcut)
    }

    /** Shortcut in lower case to its text. Your own ones win over the ones of the mod. */
    fun active(): Map<String, String> =
        FACES.filter { isOn(it) }.associate { it.shortcut to it.text } + AddonsConfig.data.chatFacesOwn

    /** Saves one of your own. False if the shortcut or the face is not valid. */
    fun add(shortcut: String, text: String): Boolean {
        val key = shortcut.trim().lowercase()
        val face = text.replace("§", "").trim()
        if (key.isEmpty() || key.length > MAX_SHORTCUT || key.any { it.isWhitespace() || it == '§' } || key.startsWith("/")) return false
        if (face.isEmpty() || face.length > MAX_TEXT) return false
        AddonsConfig.data.chatFacesOwn[key] = face
        return true
    }

    /** Only messages: "/pc o/" changes, "/warp :star:" doesn't. */
    internal fun command(command: String, faces: Map<String, String>): String {
        val parts = command.split(" ", limit = 3)
        val name = parts[0].lowercase()
        val start = when {
            name in CHATS && parts.size > 1 -> name.length + 1
            parts.size > 2 && (name in CHATS_TO || name in GROUPS && parts[1].equals("chat", true)) ->
                name.length + parts[1].length + 2
            else -> return command
        }
        // One less than in the chat: the slash
        return command.substring(0, start) + replace(command.substring(start), faces, MAX_MESSAGE - 1 - start)
    }

    /** Whole words ("to/from" stays), and :codes: also next to other text. Stops before the message gets too long. */
    internal fun replace(message: String, faces: Map<String, String>, max: Int = MAX_MESSAGE): String {
        var length = message.length
        fun face(written: String): String {
            val text = faces[written.lowercase()] ?: return written
            val after = length + text.length - written.length
            if (text.length > written.length && after > max) return written
            length = after
            return text
        }
        return WORD.replace(message) { word ->
            when {
                word.value.lowercase() in faces -> face(word.value)
                "://" in word.value -> word.value
                else -> CODE.replace(word.value) { face(it.value) }
            }
        }
    }
}
