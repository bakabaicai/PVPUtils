package com.pvp_utils.mixin.client;

import com.pvp_utils.client.command.CommandManager;
import com.pvp_utils.client.combat.KillConfirmManager;
import com.pvp_utils.client.modules.impl.Combat.HitMarkerRenderer;
import com.pvp_utils.client.modules.impl.Tool.ServerAutoLoginManager;
import com.pvp_utils.client.modules.impl.Render.ArmorTransparency.ArmorTransparencyManager;
import com.pvp_utils.client.modules.impl.Render.DamageNumberRenderer;
import com.pvp_utils.client.modules.impl.Render.TargetHudRenderer;
import com.pvp_utils.client.modules.impl.Render.TpsHudRenderer;
import com.pvp_utils.client.render.world.TargetEspRenderer;
import com.pvp_utils.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import com.pvp_utils.client.modules.impl.Tool.PseudoCreativeManager;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$interceptClientSlashCommands(String command, CallbackInfo ci) {
        ServerAutoLoginManager.noteOutgoingCommand(command);
        if (CommandManager.tryExecuteSlash(command)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSystemChat", at = @At("HEAD"))
    private void pvp_utils$detectLoginPrompt(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        ServerAutoLoginManager.onSystemChatMessage(packet.content().getString());
    }

    @Inject(method = "handleSystemChat", at = @At("TAIL"))
    private void pvp_utils$confirmAnnouncedKill(ClientboundSystemChatPacket packet, CallbackInfo ci) {
        if (!packet.overlay()) {
            Minecraft.getInstance().execute(() -> KillConfirmManager.INSTANCE.onSystemMessage(packet.content()));
        }
    }

    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void pvp_utils$confirmDirectKill(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (packet.getEventId() == 3) {
            client.execute(() -> {
                if (client.level != null) {
                    KillConfirmManager.INSTANCE.onDeathEvent(packet.getEntity(client.level));
                }
            });
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$ignorePseudoCreativeCorrection(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (PseudoCreativeManager.blocksMovement()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerContent", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$ignorePseudoCreativeContainerSync(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        if (PseudoCreativeManager.blocksCreativePacket() && packet.containerId() == 0) {
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerSetSlot", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$ignorePseudoCreativeSlotSync(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (PseudoCreativeManager.blocksCreativePacket()
                && packet.getContainerId() == 0
                && client.player != null) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSetCursorItem", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$ignorePseudoCreativeCursorSync(ClientboundSetCursorItemPacket packet, CallbackInfo ci) {
        if (PseudoCreativeManager.blocksCreativePacket()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSetPlayerInventory", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$ignorePseudoCreativeInventorySync(ClientboundSetPlayerInventoryPacket packet, CallbackInfo ci) {
        if (PseudoCreativeManager.blocksCreativePacket()) {
            ci.cancel();
        }
    }

    @Inject(method = "handleSetTime", at = @At("HEAD"))
    private void pvp_utils$sampleServerTps(ClientboundSetTimePacket packet, CallbackInfo ci) {
        TpsHudRenderer.getInstance().onTimePacket(packet.gameTime());
    }

    @Inject(method = "handleSetTime", at = @At("HEAD"), cancellable = true)
    private void pvp_utils$overrideServerTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        if (Config.timeChange) {
            Minecraft client = Minecraft.getInstance();
            ClientLevel level = client.level;
            if (level != null) {
                long time = Math.floorMod(Config.clientTime, 24000);
                level.setTimeFromServer(packet.gameTime(), time, false);
                ci.cancel();
            }
        }
    }

    @Redirect(method = "handleSetEntityData", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ClientboundSetEntityDataPacket;packedItems()Ljava/util/List;", ordinal = 0))
    private List<SynchedEntityData.DataValue<?>> fixLocalPlayerPoseTracker(ClientboundSetEntityDataPacket packet) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) {
            Entity entity = client.level.getEntity(packet.id());
            if (entity instanceof LivingEntity living) {
                float oldHealth = living.getHealth();
                float maxHealth = living.getMaxHealth();
                for (SynchedEntityData.DataValue<?> value : packet.packedItems()) {
                    if (value.serializer().equals(EntityDataSerializers.FLOAT) && value.value() instanceof Float newHealth) {
                        if (newHealth >= 0.0f && newHealth <= maxHealth + 0.01f && Math.abs(newHealth - oldHealth) >= 0.05f) {
                            DamageNumberRenderer.getInstance().syncHealth(living, newHealth);
                            break;
                        }
                    }
                }
            }
        }
        if (Config.noDoubleSneak && client.level != null && client.player != null) {
            Entity entity = client.level.getEntity(packet.id());
            if (entity == client.player) {
                packet.packedItems().removeIf(value -> value.serializer().equals(EntityDataSerializers.POSE));
            }
        }

        return packet.packedItems();
    }

    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void onDamageEvent(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && client.player != null) {
            Entity target = client.level.getEntity(packet.entityId());
            if (target instanceof Player targetPlayer) {
                ArmorTransparencyManager.markCombat(targetPlayer);
            }
            Entity sourceCause = client.level.getEntity(packet.sourceCauseId());
            client.execute(() -> KillConfirmManager.INSTANCE.onDamage(target, sourceCause));
            if (sourceCause instanceof Player sourcePlayer) {
                ArmorTransparencyManager.markCombat(sourcePlayer);
            }
            if (target instanceof LivingEntity livingTarget && packet.sourceCauseId() == client.player.getId()) {
                Entity source = client.level.getEntity(packet.sourceDirectId());
                boolean isRanged = source instanceof Projectile;

                boolean isCrit = !isRanged &&
                        client.player.fallDistance > 0.0f &&
                        !client.player.onGround();

                int colorValue = 0xFFFFFF;
                if (isCrit) {
                    colorValue = 0xFF0000;
                } else if (isRanged) {
                    colorValue = 0x00FF00;
                }

                final int finalColor = colorValue;
                client.execute(() -> {
                    HitMarkerRenderer.getInstance().onHit(isRanged, finalColor);
                    TargetHudRenderer.getInstance().onHit(livingTarget);
                    TargetEspRenderer.onAttack(livingTarget);
                });
            }
        }
    }

}
