package dev.triplea.addons.feature

import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.hud.HudElement
import dev.triplea.addons.util.StyledText

/** Big text for the Floor 4 boss. */
object BossAlert : HudElement("boss_alert", "F4 alerts", 0.5f, 0.3f) {

    private const val SHOWN_MS = 2000L

    private var text = ""
    private var until = 0L

    fun show(text: String, sound: Boolean) {
        this.text = StyledText.render(text)
        until = System.currentTimeMillis() + SHOWN_MS
        if (sound) DungeonQol.playSound(1, 100)
    }

    fun clear() { until = 0L }

    override val centerAnchored: Boolean get() = true
    override val background: Boolean get() = false
    override val defaultScale: Float get() = 2.5f

    override fun isEnabled(): Boolean {
        val d = AddonsConfig.data
        return d.thornHelper && (d.thornBowAlert || d.thornLastBear)
    }

    override fun shouldShow() = System.currentTimeMillis() < until
    override fun lines(example: Boolean) = listOf(if (example) "§c§lLast bear" else text)
}
