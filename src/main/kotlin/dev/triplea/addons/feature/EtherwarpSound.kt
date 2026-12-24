package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import kotlin.math.abs

/** Your own sound for the Etherwarp instead of the dragon one. It plays when the server says you went, never before. */
object EtherwarpSound {

    private val d get() = AddonsConfig.data

    /** The dragon sound always comes with this pitch when it is an Etherwarp. */
    private const val PITCH = 0.53968257f

    private val SOUNDS: List<Pair<String, () -> SoundEvent>> = listOf(
        "Chime" to { SoundEvents.AMETHYST_BLOCK_CHIME },
        "Pling" to { SoundEvents.NOTE_BLOCK_PLING.value() },
        "Orb" to { SoundEvents.EXPERIENCE_ORB_PICKUP },
        "Bell" to { SoundEvents.NOTE_BLOCK_BELL.value() },
        "Enderman" to { SoundEvents.ENDERMAN_TELEPORT },
        "Shulker" to { SoundEvents.SHULKER_TELEPORT },
        "Beacon" to { SoundEvents.BEACON_POWER_SELECT },
        "Firework" to { SoundEvents.FIREWORK_ROCKET_LAUNCH },
    )
    val COUNT get() = SOUNDS.size

    fun name(): String = SOUNDS[d.etherwarpSoundType.coerceIn(SOUNDS.indices)].first

    /** True when the game must not play it. */
    @JvmStatic
    fun onSound(p: ClientboundSoundPacket): Boolean {
        if (!d.etherwarpSound || !Minecraft.getInstance().isSameThread || !isEtherwarp(p)) return false
        play()
        return true
    }

    private fun isEtherwarp(p: ClientboundSoundPacket) = p.sound.value() == SoundEvents.ENDER_DRAGON_HURT && abs(p.pitch - PITCH) < 0.0001f

    /** The game's own chime is very quiet, a fifth of the others. */
    private fun gain(sound: SoundEvent) = if (sound == SoundEvents.AMETHYST_BLOCK_CHIME) 5f else 1f

    /** The game plays nothing louder than 100 %, so 250 % is the same sound two and a half times. */
    fun play() {
        val sound = SOUNDS[d.etherwarpSoundType.coerceIn(SOUNDS.indices)].second()
        val pitch = d.etherwarpSoundPitch.coerceIn(50, 200) / 100f
        var left = d.etherwarpSoundVolume.coerceIn(0, 300)
        while (left > 0) {
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(sound, pitch, minOf(left, 100) / 100f * gain(sound)))
            left -= 100
        }
    }

    private var lastPreview = 0L

    /** While a slider moves: not one sound for each step. */
    fun preview() {
        val now = System.currentTimeMillis()
        if (now - lastPreview < 180) return
        lastPreview = now
        play()
    }
}
