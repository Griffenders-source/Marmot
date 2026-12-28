package com.griffenders.marmotte.fabric;

import com.griffenders.marmotte.Loader.Reason;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Tickets have no owner, so a chunk is released only when nobody asks for it any more. */
final class RunningChunks {
    private record Holder(Reason reason, UUID owner) {}

    private static final TicketType TICKET = new TicketType(TicketType.NO_TIMEOUT,
            TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    private static final int ENTITY_TICKING = 2;

    private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<Set<Holder>>> RUNNING = new HashMap<>();

    private RunningChunks() {}

    static void force(ServerLevel level, Reason reason, UUID owner, int x, int z, boolean add) {
        var chunks = RUNNING.computeIfAbsent(level.dimension(), key -> new Long2ObjectOpenHashMap<>());
        var pos = new ChunkPos(x, z);
        var holders = chunks.computeIfAbsent(pos.toLong(), key -> new HashSet<>());
        if (add) {
            if (holders.isEmpty()) {
                level.getChunkSource().addTicketWithRadius(TICKET, pos, ENTITY_TICKING);
            }
            holders.add(new Holder(reason, owner));
            return;
        }
        if (holders.remove(new Holder(reason, owner)) && holders.isEmpty()) {
            level.getChunkSource().removeTicketWithRadius(TICKET, pos, ENTITY_TICKING);
        }
        if (holders.isEmpty()) {
            chunks.remove(pos.toLong());
        }
    }
}
