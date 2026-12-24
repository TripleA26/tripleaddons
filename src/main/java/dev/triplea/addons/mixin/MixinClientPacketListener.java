package dev.triplea.addons.mixin;

import dev.triplea.addons.feature.DragonSpawnTimer;
import dev.triplea.addons.feature.EtherwarpSound;
import dev.triplea.addons.feature.GyroArea;
import dev.triplea.addons.feature.Blessings;
import dev.triplea.addons.feature.DragonVisuals;
import dev.triplea.addons.feature.DungeonScore;
import dev.triplea.addons.feature.KingRelic;
import dev.triplea.addons.feature.MageBeam;
import dev.triplea.addons.feature.Ragnarock;
import dev.triplea.addons.feature.SecretSound;
import dev.triplea.addons.feature.SpringBoots;
import dev.triplea.addons.feature.puzzle.PuzzleSolvers;
import dev.triplea.addons.util.PingProbe;
import dev.triplea.addons.util.ServerClock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reads packets: M7 dragon spawn timer and health, mimic death for the score, mage beams, secrets. */
@Mixin(ClientPacketListener.class)
public abstract class MixinClientPacketListener {

    @Inject(method = "handleParticleEvent", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$particles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        // Any thread: DragonSpawnTimer moves it to the client thread itself (these packets may arrive off-thread)
        DragonSpawnTimer.onParticle(packet);
        GyroArea.onParticle(packet);
        // Only what you see: the particles of a mage beam that is drawn in your own style
        if (MageBeam.onParticle(packet)) ci.cancel();
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"), require = 0)
    private void tripleAddons$entityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        // Runs once on the network thread and again on the client thread; DungeonScore only acts on the client thread
        DungeonScore.onEntityEvent(packet);
    }

    @Inject(method = "handleSetEntityData", at = @At("RETURN"), require = 0)
    private void tripleAddons$entityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
        DragonVisuals.onEntityData(packet);
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), require = 0)
    private void tripleAddons$teleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        PuzzleSolvers.onTeleport(packet);
    }

    @Inject(method = "handleSoundEvent", at = @At("HEAD"), cancellable = true, require = 0)
    private void tripleAddons$sound(ClientboundSoundPacket packet, CallbackInfo ci) {
        SecretSound.onSound(packet);
        KingRelic.onSound(packet);
        GyroArea.onSound(packet);
        SpringBoots.onSound(packet);
        Ragnarock.onSound(packet);
        if (EtherwarpSound.onSound(packet)) ci.cancel();
    }

    @Inject(method = "handleSystemChat", at = @At("HEAD"), require = 0)
    private void tripleAddons$systemChat(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        GyroArea.onText(packet.content(), packet.overlay());
        Ragnarock.onText(packet.content(), packet.overlay());
    }

    @Inject(method = "setActionBarText", at = @At("HEAD"), require = 0)
    private void tripleAddons$actionBar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
        GyroArea.onText(packet.text(), true);
        Ragnarock.onText(packet.text(), true);
    }

    @Inject(method = "handleSetTime", at = @At("HEAD"), require = 0)
    private void tripleAddons$worldTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) ServerClock.onWorldTime(packet.gameTime());
    }

    @Inject(method = "handleTakeItemEntity", at = @At("HEAD"), require = 0)
    private void tripleAddons$takeItem(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        SecretSound.onTake(packet);
    }

    @Inject(method = "handleTabListCustomisation", at = @At("HEAD"), require = 0)
    private void tripleAddons$tabList(ClientboundTabListPacket packet, CallbackInfo ci) {
        Blessings.onTabList(packet);
    }

    @Inject(method = "handlePongResponse", at = @At("HEAD"), require = 0)
    private void tripleAddons$pong(ClientboundPongResponsePacket packet, CallbackInfo ci) {
        PingProbe.onPong(packet.time());
    }
}
