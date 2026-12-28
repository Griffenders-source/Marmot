package com.griffenders.marmotte;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.world.chunk.TicketController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;

/** Chunks an operator chose to keep running with /marmotte keep. */
final class KeptChunks extends SavedData {
    static final TicketController TICKETS = new TicketController(ResourceLocation.fromNamespaceAndPath(Marmotte.ID, "kept"),
            (level, helper) -> List.copyOf(helper.getEntityTickets().keySet()).forEach(helper::removeAllTickets));

    private static final UUID OWNER = new UUID(0, 0);
    private static final Factory<KeptChunks> FACTORY = new Factory<>(KeptChunks::new, KeptChunks::load);
    private static final Codec<Map<ResourceKey<Level>, LongStream>> CODEC =
            Codec.unboundedMap(ResourceKey.codec(Registries.DIMENSION), Codec.LONG_STREAM);

    record Area(ResourceKey<Level> dimension, ChunkPos first, ChunkPos last, int chunks) {}

    private final Map<ResourceKey<Level>, LongSet> chunks = new HashMap<>();

    static KeptChunks of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "marmotte_kept");
    }

    /** Returns how many chunks actually changed. */
    int set(ServerLevel level, ChunkPos from, ChunkPos to, boolean keep) {
        LongSet kept = chunks.computeIfAbsent(level.dimension(), key -> new LongOpenHashSet());
        int changed = 0;
        for (ChunkPos pos : (Iterable<ChunkPos>) ChunkPos.rangeClosed(from, to)::iterator) {
            if (keep ? kept.add(pos.toLong()) : kept.remove(pos.toLong())) {
                TICKETS.forceChunk(level, OWNER, pos.x, pos.z, keep, true);
                changed++;
            }
        }
        setDirty();
        return changed;
    }

    int releaseAll(MinecraftServer server) {
        int released = count();
        chunks.forEach((dimension, kept) -> force(server, dimension, kept, false));
        chunks.clear();
        setDirty();
        return released;
    }

    void restore(MinecraftServer server) {
        chunks.forEach((dimension, kept) -> force(server, dimension, kept, true));
    }

    int count() {
        return chunks.values().stream().mapToInt(LongSet::size).sum();
    }

    /** Neighbouring chunks are listed as one area. */
    List<Area> areas() {
        var areas = new ArrayList<Area>();
        chunks.forEach((dimension, kept) -> {
            var left = new LongOpenHashSet(kept);
            while (!left.isEmpty()) {
                areas.add(takeArea(dimension, left));
            }
        });
        return areas;
    }

    private static Area takeArea(ResourceKey<Level> dimension, LongSet left) {
        var queue = new LongArrayFIFOQueue();
        long start = left.iterator().nextLong();
        left.remove(start);
        queue.enqueue(start);
        ChunkPos first = new ChunkPos(start);
        ChunkPos last = first;
        int size = 0;
        while (!queue.isEmpty()) {
            var pos = new ChunkPos(queue.dequeueLong());
            size++;
            first = new ChunkPos(Math.min(first.x, pos.x), Math.min(first.z, pos.z));
            last = new ChunkPos(Math.max(last.x, pos.x), Math.max(last.z, pos.z));
            ChunkPos.rangeClosed(pos, 1).mapToLong(ChunkPos::toLong).filter(left::remove).forEach(queue::enqueue);
        }
        return new Area(dimension, first, last, size);
    }

    private static void force(MinecraftServer server, ResourceKey<Level> dimension, LongSet kept, boolean add) {
        ServerLevel level = server.getLevel(dimension);
        if (level != null) {
            kept.forEach(chunk -> TICKETS.forceChunk(level, OWNER, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), add, true));
        }
    }

    private static KeptChunks load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new KeptChunks();
        CODEC.parse(NbtOps.INSTANCE, tag.get("chunks")).result().ifPresent(saved ->
                saved.forEach((dimension, kept) -> data.chunks.put(dimension, new LongOpenHashSet(kept.toArray()))));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var streams = new HashMap<ResourceKey<Level>, LongStream>();
        chunks.forEach((dimension, kept) -> streams.put(dimension, kept.longStream()));
        tag.put("chunks", CODEC.encodeStart(NbtOps.INSTANCE, streams).getOrThrow());
        return tag;
    }
}
