package com.griffenders.marmotte;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.world.chunk.TicketController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keeps the chunks around the place where each player logged out running until they come back. */
final class LogoutZones extends SavedData {
    // Tickets are rebuilt from our own data once the server has started, the ones NeoForge saved could be outdated
    static final TicketController TICKETS = new TicketController(ResourceLocation.fromNamespaceAndPath(Marmotte.ID, "logout"),
            (level, helper) -> List.copyOf(helper.getEntityTickets().keySet()).forEach(helper::removeAllTickets));

    private static final long HOUR = 3_600_000;
    private static final Factory<LogoutZones> FACTORY = new Factory<>(LogoutZones::new, LogoutZones::load);

    private record Zone(ResourceKey<Level> dimension, int x, int z, int radius, long since) {
        static final Codec<Zone> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Zone::dimension),
                Codec.INT.fieldOf("x").forGetter(Zone::x),
                Codec.INT.fieldOf("z").forGetter(Zone::z),
                Codec.INT.fieldOf("radius").forGetter(Zone::radius),
                Codec.LONG.fieldOf("since").forGetter(Zone::since)
        ).apply(instance, Zone::new));
        static final Codec<Map<UUID, Zone>> MAP_CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, CODEC);

        Zone resized(int newRadius) {
            return new Zone(dimension, x, z, newRadius, since);
        }

        boolean expired() {
            int hours = MarmotteConfig.LOGOUT_HOURS.get();
            return hours > 0 && System.currentTimeMillis() - since > hours * HOUR;
        }
    }

    private final Map<UUID, Zone> zones = new HashMap<>();

    static LogoutZones of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "marmotte_logout");
    }

    void playerLeft(ServerPlayer player) {
        if (!MarmotteConfig.LOGOUT.get()) {
            return;
        }
        var chunk = player.chunkPosition();
        var zone = new Zone(player.level().dimension(), chunk.x, chunk.z, MarmotteConfig.LOGOUT_RADIUS.get(), System.currentTimeMillis());
        zones.put(player.getUUID(), zone);
        force(player.server, player.getUUID(), zone, true);
        setDirty();
    }

    void playerJoined(ServerPlayer player) {
        remove(player.server, player.getUUID());
    }

    void restore(MinecraftServer server) {
        refresh(server);
        zones.forEach((player, zone) -> force(server, player, zone, true));
    }

    /** Applies configuration changes and expiry. */
    void refresh(MinecraftServer server) {
        int radius = MarmotteConfig.LOGOUT_RADIUS.get();
        for (var entry : List.copyOf(zones.entrySet())) {
            Zone zone = entry.getValue();
            if (!MarmotteConfig.LOGOUT.get() || zone.expired()) {
                remove(server, entry.getKey());
            } else if (zone.radius != radius) {
                force(server, entry.getKey(), zone, false);
                zones.put(entry.getKey(), zone.resized(radius));
                force(server, entry.getKey(), zone.resized(radius), true);
                setDirty();
            }
        }
    }

    int count() {
        return zones.size();
    }

    private void remove(MinecraftServer server, UUID player) {
        Zone zone = zones.remove(player);
        if (zone != null) {
            force(server, player, zone, false);
            setDirty();
        }
    }

    private static void force(MinecraftServer server, UUID player, Zone zone, boolean add) {
        ServerLevel level = server.getLevel(zone.dimension);
        if (level == null) {
            return;
        }
        for (int x = zone.x - zone.radius; x <= zone.x + zone.radius; x++) {
            for (int z = zone.z - zone.radius; z <= zone.z + zone.radius; z++) {
                TICKETS.forceChunk(level, player, x, z, add, true);
            }
        }
    }

    private static LogoutZones load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new LogoutZones();
        Zone.MAP_CODEC.parse(NbtOps.INSTANCE, tag.get("zones")).result().ifPresent(data.zones::putAll);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        Tag saved = Zone.MAP_CODEC.encodeStart(NbtOps.INSTANCE, zones).getOrThrow();
        tag.put("zones", saved);
        return tag;
    }
}
