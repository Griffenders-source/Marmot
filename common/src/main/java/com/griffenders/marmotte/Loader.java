package com.griffenders.marmotte;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.level.ServerLevel;

import java.nio.file.Path;
import java.util.UUID;

/** What NeoForge and Fabric do differently. */
public interface Loader {
    enum Reason { KEPT, LOGOUT }

    Path configFolder();

    boolean isLoaded(String mod);

    /** Loads a chunk and keeps everything in it running, crops included, without any player around. */
    void force(ServerLevel level, Reason reason, UUID owner, int x, int z, boolean add);

    boolean hasForcedChunks(ServerLevel level);

    ServerStatus describe(ServerStatus status, Component description);
}
