package com.griffenders.marmotte;

import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(value = Marmotte.ID, dist = Dist.DEDICATED_SERVER)
public class Marmotte {
    public static final String ID = "marmotte";
    public static final Slumber SLUMBER = new Slumber();

    private final Distances distances = new Distances(SLUMBER.memory());

    public Marmotte(ModContainer container, IEventBus modBus) {
        container.registerConfig(ModConfig.Type.COMMON, MarmotteConfig.SPEC, "marmotte/server.toml");
        modBus.addListener((RegisterTicketControllersEvent event) -> {
            event.register(LogoutZones.TICKETS);
            event.register(KeptChunks.TICKETS);
        });

        var bus = NeoForge.EVENT_BUS;
        bus.addListener(MarmotteCommand::register);
        bus.addListener(this::started);
        bus.addListener(this::stopping);
        bus.addListener(this::tick);
        bus.addListener(this::joined);
        bus.addListener(this::left);
    }

    private void started(ServerStartedEvent event) {
        KeptChunks.of(event.getServer()).restore(event.getServer());
        LogoutZones.of(event.getServer()).restore(event.getServer());
        SLUMBER.memory().measureBase();
    }

    // Players still online at this point never get a logout event
    private void stopping(ServerStoppingEvent event) {
        event.getServer().getPlayerList().getPlayers().forEach(LogoutZones.of(event.getServer())::playerLeft);
    }

    private void tick(ServerTickEvent.Post event) {
        var server = (DedicatedServer) event.getServer();
        distances.tick(server);
        if (server.getTickCount() % 100 == 0) {
            LogoutZones.of(server).refresh(server);
        }
    }

    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        var player = (ServerPlayer) event.getEntity();
        LogoutZones.of(player.server).playerJoined(player);
    }

    private void left(PlayerEvent.PlayerLoggedOutEvent event) {
        var player = (ServerPlayer) event.getEntity();
        LogoutZones.of(player.server).playerLeft(player);
    }
}
