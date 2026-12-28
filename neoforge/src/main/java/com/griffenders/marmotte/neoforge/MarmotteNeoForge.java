package com.griffenders.marmotte.neoforge;

import com.griffenders.marmotte.Loader;
import com.griffenders.marmotte.Marmotte;
import com.griffenders.marmotte.MarmotteCommand;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.world.chunk.ForcedChunkManager;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

@Mod(value = Marmotte.ID, dist = Dist.DEDICATED_SERVER)
public class MarmotteNeoForge implements Loader {
    private static final TicketController KEPT = controller("kept");
    private static final TicketController LOGOUT = controller("logout");

    public MarmotteNeoForge(IEventBus modBus) {
        Marmotte.start(this);
        modBus.addListener((RegisterTicketControllersEvent event) -> {
            event.register(KEPT);
            event.register(LOGOUT);
        });

        var bus = NeoForge.EVENT_BUS;
        bus.addListener((RegisterCommandsEvent event) -> MarmotteCommand.register(event.getDispatcher()));
        bus.addListener((ServerStartedEvent event) -> Marmotte.started(event.getServer()));
        bus.addListener((ServerStoppingEvent event) -> Marmotte.stopping(event.getServer()));
        bus.addListener((ServerTickEvent.Post event) -> Marmotte.tick(event.getServer()));
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> Marmotte.joined((ServerPlayer) event.getEntity()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> Marmotte.left((ServerPlayer) event.getEntity()));
    }

    // Tickets are rebuilt from our own data once the server has started, the ones NeoForge saved could be outdated
    private static TicketController controller(String name) {
        return new TicketController(Identifier.fromNamespaceAndPath(Marmotte.ID, name),
                (level, helper) -> List.copyOf(helper.getEntityTickets().keySet()).forEach(helper::removeAllTickets));
    }

    @Override
    public Path configFolder() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isLoaded(String mod) {
        return ModList.get().isLoaded(mod);
    }

    @Override
    public void force(ServerLevel level, Reason reason, UUID owner, int x, int z, boolean add) {
        (reason == Reason.KEPT ? KEPT : LOGOUT).forceChunk(level, owner, x, z, add, true);
    }

    @Override
    public boolean hasForcedChunks(ServerLevel level) {
        return level.getChunkSource().hasActiveTickets() || ForcedChunkManager.hasForcedChunks(level);
    }

    @Override
    public ServerStatus describe(ServerStatus status, Component description) {
        return new ServerStatus(description, status.players(), status.version(), status.favicon(),
                status.enforcesSecureChat(), status.isModded());
    }
}
