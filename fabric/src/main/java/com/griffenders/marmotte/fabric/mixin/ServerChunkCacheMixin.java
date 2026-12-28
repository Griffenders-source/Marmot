package com.griffenders.marmotte.fabric.mixin;

import com.griffenders.marmotte.fabric.RunningChunks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheMixin {
    @Shadow
    @Final
    ServerLevel level;

    @WrapOperation(method = "tickChunks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;isNaturalSpawningAllowed(Lnet/minecraft/world/level/ChunkPos;)Z"))
    private boolean marmotte$tickKeptChunk(ServerLevel level, ChunkPos pos, Operation<Boolean> original) {
        return original.call(level, pos) || RunningChunks.contains(level, pos);
    }

    @WrapOperation(method = "tickChunks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;anyPlayerCloseEnoughForSpawning(Lnet/minecraft/world/level/ChunkPos;)Z"))
    private boolean marmotte$tickWithoutPlayers(ChunkMap chunkMap, ChunkPos pos, Operation<Boolean> original) {
        return original.call(chunkMap, pos) || RunningChunks.contains(level, pos);
    }
}
