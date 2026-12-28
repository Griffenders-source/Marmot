package com.griffenders.marmotte.fabric.mixin;

import com.griffenders.marmotte.Marmotte;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @ModifyExpressionValue(method = "tickChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;getAllLevels()Ljava/lang/Iterable;"))
    private Iterable<ServerLevel> marmotte$onlyRunningLevels(Iterable<ServerLevel> levels) {
        return Marmotte.SLUMBER.runningLevels(levels);
    }
}
