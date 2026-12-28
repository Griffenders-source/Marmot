package com.griffenders.marmotte.fabric;

import com.griffenders.marmotte.Loader.Reason;
import com.griffenders.marmotte.fabric.mixin.DistanceManagerAccessor;
import com.griffenders.marmotte.fabric.mixin.ServerChunkCacheAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Vanilla loads forced chunks but skips crops and mob spawning there, so ours are remembered for the mixins. */
public final class RunningChunks {
    private record Holder(Reason reason, UUID owner) {}

    private static final TicketType<UUID> KEPT = TicketType.create("marmotte:kept", Comparator.<UUID>naturalOrder());
    private static final TicketType<UUID> LOGOUT = TicketType.create("marmotte:logout", Comparator.<UUID>naturalOrder());
    private static final Set<TicketType<?>> VANILLA = Set.of(TicketType.START, TicketType.DRAGON, TicketType.PLAYER,
            TicketType.FORCED, TicketType.LIGHT, TicketType.PORTAL, TicketType.POST_TELEPORT, TicketType.UNKNOWN);
    private static final int ENTITY_TICKING = 2;
    private static final int LOWEST_TICKING_LEVEL = 32;

    private static final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<Set<Holder>>> RUNNING = new HashMap<>();

    private RunningChunks() {}

    static void force(ServerLevel level, Reason reason, UUID owner, int x, int z, boolean add) {
        var chunks = RUNNING.computeIfAbsent(level.dimension(), key -> new Long2ObjectOpenHashMap<>());
        var pos = new ChunkPos(x, z);
        var type = reason == Reason.KEPT ? KEPT : LOGOUT;
        if (add) {
            chunks.computeIfAbsent(pos.toLong(), key -> new HashSet<>()).add(new Holder(reason, owner));
            level.getChunkSource().addRegionTicket(type, pos, ENTITY_TICKING, owner);
            return;
        }
        level.getChunkSource().removeRegionTicket(type, pos, ENTITY_TICKING, owner);
        Set<Holder> holders = chunks.get(pos.toLong());
        if (holders != null && holders.remove(new Holder(reason, owner)) && holders.isEmpty()) {
            chunks.remove(pos.toLong());
        }
    }

    public static boolean contains(ServerLevel level, ChunkPos pos) {
        var chunks = RUNNING.get(level.dimension());
        return chunks != null && chunks.containsKey(pos.toLong());
    }

    public static boolean any(ServerLevel level) {
        var chunks = RUNNING.get(level.dimension());
        return chunks != null && !chunks.isEmpty();
    }

    /** Fabric has no common list of chunk loaders: a lasting ticket of a type unknown to vanilla is one. */
    static boolean anyLoader(ServerLevel level) {
        if (any(level) || !level.getForcedChunks().isEmpty()) {
            return true;
        }
        var manager = ((ServerChunkCacheAccessor) level.getChunkSource()).marmotte$distanceManager();
        for (var tickets : ((DistanceManagerAccessor) manager).marmotte$tickets().values()) {
            for (var ticket : tickets) {
                if (ticket.getType().timeout() == 0 && ticket.getTicketLevel() <= LOWEST_TICKING_LEVEL
                        && !VANILLA.contains(ticket.getType())) {
                    return true;
                }
            }
        }
        return false;
    }
}
