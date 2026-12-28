package com.griffenders.marmotte;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerPlayer;

public final class Marmotte {
    public static final String ID = "marmotte";
    public static final Slumber SLUMBER = new Slumber();

    static Loader loader;
    private static Distances distances;

    private Marmotte() {}

    public static void start(Loader current) {
        loader = current;
        MarmotteConfig.FILE.open(loader.configFolder().resolve(ID).resolve("server.toml"));
        distances = new Distances(SLUMBER.memory());
    }

    public static void started(MinecraftServer server) {
        KeptChunks.of(server).restore(server);
        LogoutZones.of(server).restore(server);
        SLUMBER.memory().measureBase();
    }

    // Players still online at this point never get a logout event
    public static void stopping(MinecraftServer server) {
        server.getPlayerList().getPlayers().forEach(LogoutZones.of(server)::playerLeft);
    }

    public static void tick(MinecraftServer server) {
        distances.tick((DedicatedServer) server);
        if (server.getTickCount() % 100 == 0) {
            LogoutZones.of(server).refresh(server);
        }
    }

    public static void joined(ServerPlayer player) {
        LogoutZones.of(player.level().getServer()).playerJoined(player);
    }

    public static void left(ServerPlayer player) {
        LogoutZones.of(player.level().getServer()).playerLeft(player);
    }
}
