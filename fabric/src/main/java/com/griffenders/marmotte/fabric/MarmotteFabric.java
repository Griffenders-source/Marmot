package com.griffenders.marmotte.fabric;

import com.griffenders.marmotte.Loader;
import com.griffenders.marmotte.Marmotte;
import com.griffenders.marmotte.MarmotteCommand;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.level.ServerLevel;

import java.nio.file.Path;
import java.util.UUID;

public class MarmotteFabric implements DedicatedServerModInitializer, Loader {
    @Override
    public void onInitializeServer() {
        Marmotte.start(this);
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, side) -> MarmotteCommand.register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(Marmotte::started);
        ServerLifecycleEvents.SERVER_STOPPING.register(Marmotte::stopping);
        ServerTickEvents.END_SERVER_TICK.register(Marmotte::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Marmotte.joined(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Marmotte.left(handler.player));
    }

    @Override
    public Path configFolder() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isLoaded(String mod) {
        return FabricLoader.getInstance().isModLoaded(mod);
    }

    @Override
    public void force(ServerLevel level, Reason reason, UUID owner, int x, int z, boolean add) {
        RunningChunks.force(level, reason, owner, x, z, add);
    }

    @Override
    public boolean hasForcedChunks(ServerLevel level) {
        return level.getChunkSource().hasActiveTickets();
    }

    @Override
    public ServerStatus describe(ServerStatus status, Component description) {
        return new ServerStatus(description, status.players(), status.version(), status.favicon(), status.enforcesSecureChat());
    }
}
