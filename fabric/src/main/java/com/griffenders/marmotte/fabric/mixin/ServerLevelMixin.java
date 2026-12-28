package com.griffenders.marmotte.fabric.mixin;

import com.griffenders.marmotte.fabric.RunningChunks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
    // without players, vanilla stops entities and machines after 15 seconds unless it knows of a forced chunk
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/LongSet;isEmpty()Z"))
    private boolean marmotte$countKeptChunks(boolean noForcedChunk) {
        return noForcedChunk && !RunningChunks.any((ServerLevel) (Object) this);
    }
}
