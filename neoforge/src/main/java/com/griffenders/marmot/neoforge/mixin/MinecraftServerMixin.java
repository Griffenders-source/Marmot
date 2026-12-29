package com.griffenders.marmot.neoforge.mixin;

import com.griffenders.marmot.Marmot;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @ModifyExpressionValue(method = "tickChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;getWorldArray()[Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel[] marmot$onlyRunningLevels(ServerLevel[] levels) {
        return Marmot.SLUMBER.runningLevels(levels);
    }
}
