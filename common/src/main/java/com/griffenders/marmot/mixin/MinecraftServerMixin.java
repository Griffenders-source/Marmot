package com.griffenders.marmot.mixin;

import com.griffenders.marmot.Marmot;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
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
    private static final long MARMOT$EXTRA_WAIT = TimeUnit.MILLISECONDS.toNanos(200);

    @Shadow
    private int tickCount;

    @Shadow
    private long nextTickTimeNanos;

    @Inject(method = "tickServer", at = @At("HEAD"), cancellable = true)
    private void marmot$sleep(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        var server = (DedicatedServer) (Object) this;
        if (Marmot.SLUMBER.tick(server)) {
            tickCount++;
            nextTickTimeNanos += MARMOT$EXTRA_WAIT;
            server.getConnection().tick();
            server.handleConsoleInputs();
            ci.cancel();
        }
    }

    @ModifyExpressionValue(method = "tickServer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;pauseWhenEmptySeconds()I"))
    private int marmot$replacePause(int seconds) {
        return Marmot.SLUMBER.vanillaPause(seconds);
    }

    @ModifyReturnValue(method = "getStatus", at = @At("RETURN"))
    private ServerStatus marmot$tellAsleep(ServerStatus status) {
        return Marmot.SLUMBER.describe(status);
    }
}
