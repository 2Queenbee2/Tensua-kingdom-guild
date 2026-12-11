package com.queenbee.kingdomguild.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.queenbee.kingdomguild.WarPvp;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Players at war can always hurt each other, even on a PvE server or with PvP flags off. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @WrapOperation(method = "hurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;canHarmPlayer(Lnet/minecraft/world/entity/player/Player;)Z"))
    private boolean kingdom_guild$warPvp(ServerPlayer self, Player attacker, Operation<Boolean> original) {
        if (WarPvp.enemies(self, attacker)) return true;
        return original.call(self, attacker);
    }
}
