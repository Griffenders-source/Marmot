package com.griffenders.marmotte.mixin;

import com.griffenders.marmotte.Marmotte;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    // five times slower than usual: a frozen server only has to answer connections and commands
    @Unique
    private static final long MARMOTTE$EXTRA_WAIT = TimeUnit.MILLISECONDS.toNanos(200);

    @Shadow
    private int tickCount;

    @Shadow
    private long nextTickTimeNanos;

    @Inject(method = "tickServer", at = @At("HEAD"), cancellable = true)
    private void marmotte$sleep(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        var server = (DedicatedServer) (Object) this;
        if (Marmotte.SLUMBER.tick(server)) {
            tickCount++;
            nextTickTimeNanos += MARMOTTE$EXTRA_WAIT;
            server.getConnection().tick();
            server.handleConsoleInputs();
            ci.cancel();
        }
    }

    @ModifyReturnValue(method = "getStatus", at = @At("RETURN"))
    private ServerStatus marmotte$tellAsleep(ServerStatus status) {
        return Marmotte.SLUMBER.describe(status);
    }

    @ModifyExpressionValue(method = "tickChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;getWorldArray()[Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel[] marmotte$onlyRunningLevels(ServerLevel[] levels) {
        return Marmotte.SLUMBER.runningLevels(levels);
    }
}
