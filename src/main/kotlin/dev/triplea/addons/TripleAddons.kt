package dev.triplea.addons

import dev.triplea.addons.command.AddonsCommands
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.dungeon.DungeonRun
import dev.triplea.addons.dungeon.RewardChests
import dev.triplea.addons.event.Events
import dev.triplea.addons.feature.AstralSky
import dev.triplea.addons.feature.DragonVisuals
import dev.triplea.addons.feature.ChestDrops
import dev.triplea.addons.feature.DungeonScore
import dev.triplea.addons.feature.SprayAlert
import dev.triplea.addons.feature.AutoKick
import dev.triplea.addons.feature.BatTracer
import dev.triplea.addons.feature.DragonSpawnTimer
import dev.triplea.addons.feature.Farewell
import dev.triplea.addons.feature.Greeter
import dev.triplea.addons.feature.I4Alert
import dev.triplea.addons.feature.MaskTimers
import dev.triplea.addons.feature.StarMobs
import dev.triplea.addons.feature.IceSprayTimer
import dev.triplea.addons.feature.IHateDiorite
import dev.triplea.addons.feature.P3Stats
import dev.triplea.addons.feature.ProfitTracker
import dev.triplea.addons.feature.RunSplits
import dev.triplea.addons.feature.RunTimerHud
import dev.triplea.addons.feature.PartyDisband
import dev.triplea.addons.feature.Webhook
import dev.triplea.addons.render.SkyRenderType
import dev.triplea.addons.gui.CroesusMenu
import dev.triplea.addons.render.TracerRenderTypes
import dev.triplea.addons.util.CommandQueue
import dev.triplea.addons.util.DungeonState
import dev.triplea.addons.util.Keybinds
import net.fabricmc.api.ClientModInitializer

/** TripleAddons: client entrypoint. */
object TripleAddons : ClientModInitializer {

    const val MOD_ID = "tripleaddons"

    override fun onInitializeClient() {
        Events.init()
        AddonsConfig.load()
        Edition.init()
        TracerRenderTypes.init()
        SkyRenderType.init()
        // Core trackers first, so features see the updated state in the same event
        DungeonState.init()
        DungeonRun.init()
        CommandQueue.init()
        dev.triplea.addons.util.Party.init()
        dev.triplea.addons.util.PingProbe.init()
        AutoKick.init()
        Greeter.init()
        Farewell.init()
        IHateDiorite.init()
        P3Stats.init()
        I4Alert.init()
        PartyDisband.init()
        dev.triplea.addons.feature.ChatCommands.init() // before AutoRequeue: a "!dt" stops it
        dev.triplea.addons.feature.AutoRequeue.init()
        dev.triplea.addons.feature.ChatFaces.init()
        BatTracer.init()
        AstralSky.init()
        dev.triplea.addons.util.ServerClock.init()
        dev.triplea.addons.feature.LagMeter.init()
        DragonVisuals.init()
        RewardChests.init()
        ChestDrops.init()
        ProfitTracker.init()
        CroesusMenu.init()
        dev.triplea.addons.gui.FinderMenu.init()
        DungeonScore.init()
        dev.triplea.addons.dungeon.map.DungeonMap.init()
        dev.triplea.addons.feature.DungeonMapHud.init()
        dev.triplea.addons.feature.Blessings.init()
        SprayAlert.init()
        Webhook.init()
        RunTimerHud.init()
        RunSplits.init()
        IceSprayTimer.init()
        DragonSpawnTimer.init()
        MaskTimers.init()
        dev.triplea.addons.feature.DungeonQol.init()
        dev.triplea.addons.feature.SecretSound.init()
        dev.triplea.addons.feature.RunRecap.init() // after RunSplits: its lines go below the time
        dev.triplea.addons.dungeon.map.RoomClear.init()
        dev.triplea.addons.feature.BloodHelper.init()
        dev.triplea.addons.gui.LeapMenu.init()
        dev.triplea.addons.gui.TerminalMenu.init()
        dev.triplea.addons.gui.SlotLinks.init()
        dev.triplea.addons.feature.MageBeam.init()
        dev.triplea.addons.feature.SharedLooks.init()
        dev.triplea.addons.feature.PlayerInfo.init()
        StarMobs.init() // after BatTracer: both draw in the always-on-top phase
        dev.triplea.addons.render.BossMarks.init() // after BatTracer too
        dev.triplea.addons.feature.LividSolver.init()
        dev.triplea.addons.feature.ThornHelper.init()
        dev.triplea.addons.feature.TerracottaTimer.init()
        dev.triplea.addons.feature.puzzle.PuzzleSolvers.init()
        dev.triplea.addons.feature.EtherwarpGuide.init()
        dev.triplea.addons.feature.BlockOverlay.init() // after EtherwarpGuide: leaves the block it marks alone
        dev.triplea.addons.feature.GyroArea.init()
        dev.triplea.addons.feature.SpringBoots.init()
        dev.triplea.addons.feature.Ragnarock.init()
        dev.triplea.addons.feature.BossTimers.init()
        dev.triplea.addons.feature.GateMarker.init()
        dev.triplea.addons.feature.SimonSaysSolver.init()
        dev.triplea.addons.feature.I4Helper.init()
        dev.triplea.addons.feature.KingRelic.init()
        dev.triplea.addons.hud.HudManager.register(dev.triplea.addons.feature.BossAlert)
        AddonsCommands.init()
        Keybinds.init()
    }
}
