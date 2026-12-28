package com.griffenders.marmotte;

import com.griffenders.marmotte.MarmotteConfig.DistanceMode;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.server.dedicated.DedicatedServer;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import java.util.regex.Pattern;

final class Distances {
    private static final Logger LOGGER = LogUtils.getLogger();
    // Measured on a 400-mod server: 0.2 to 0.5 MB of heap per loaded chunk
    private static final double CHUNK_MB = 0.5;
    private static final int PLAYER_MB = 30;
    // Java needs the rest as working room, garbage collection gets slow without it
    private static final double USABLE_HEAP = 0.6;

    private static final Pattern FORMAT = Pattern.compile("\\d{1,3}:\\d{1,2}:\\d{1,2}");

    private record Step(int players, int view, int simulation) {
        static Step parse(String text) {
            String[] parts = text.split(":");
            return new Step(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        }
    }

    private Step current;
    private Step candidate;
    private long candidateSince;
    private long nextLook;

    private final Memory memory;
    private final boolean conflict = ModList.get().isLoaded("dynamic_performance");

    Distances(Memory memory) {
        this.memory = memory;
        if (conflict) {
            LOGGER.warn("Dynamic Performance already changes the distances, Marmotte leaves them alone");
        }
    }

    static boolean isValid(Object value) {
        if (!(value instanceof String text) || !FORMAT.matcher(text).matches()) {
            return false;
        }
        Step step = Step.parse(text);
        return step.players >= 1 && step.view >= 2 && step.view <= 32 && step.simulation >= 2 && step.simulation <= step.view;
    }

    void tick(DedicatedServer server) {
        long now = Util.getMillis();
        if (now < nextLook) {
            return;
        }
        nextLook = now + 1000;

        DistanceMode mode = conflict ? DistanceMode.OFF : MarmotteConfig.DISTANCES.get();
        if (mode == DistanceMode.OFF || mode == DistanceMode.AUTO && memory.base() == 0) {
            if (current != null) {
                apply(server, fromProperties(server));
                current = null;
            }
            return;
        }
        // An empty server counts as one player, so the first one to come back finds the right distance
        int players = Math.max(1, server.getPlayerCount());
        Step wanted = mode == DistanceMode.AUTO ? automatic(server, players) : stepFor(server, players);
        if (!wanted.equals(candidate)) {
            candidate = wanted;
            candidateSince = now;
        }
        boolean settled = now - candidateSince >= MarmotteConfig.DISTANCES_DELAY.get() * 1000L;
        if (!wanted.equals(current) && (settled || current == null)) {
            apply(server, wanted);
            current = wanted;
        }
    }

    private Step automatic(DedicatedServer server, int players) {
        Step most = fromProperties(server);
        long heap = Runtime.getRuntime().maxMemory() >> 20;
        double room = heap * USABLE_HEAP - memory.base() - players * PLAYER_MB;
        double chunksEach = room / CHUNK_MB / players;

        int view = most.view;
        int least = Math.min(MarmotteConfig.MIN_VIEW.get(), most.view);
        while (view > least && (2 * view + 1) * (2 * view + 1) > chunksEach) {
            view--;
        }
        int simulation = Math.max(Math.min(4, most.simulation), most.simulation * view / most.view);
        return new Step(0, view, Math.min(simulation, view));
    }

    private static Step stepFor(DedicatedServer server, int players) {
        Step best = fromProperties(server);
        for (String text : MarmotteConfig.STEPS.get()) {
            Step step = Step.parse(text);
            if (step.players <= players && step.players > best.players) {
                best = step;
            }
        }
        return best;
    }

    private static Step fromProperties(DedicatedServer server) {
        var properties = server.getProperties();
        return new Step(0, properties.viewDistance, properties.simulationDistance);
    }

    private static void apply(DedicatedServer server, Step step) {
        var players = server.getPlayerList();
        if (players.getViewDistance() == step.view && players.getSimulationDistance() == step.simulation) {
            return;
        }
        players.setViewDistance(step.view);
        players.setSimulationDistance(step.simulation);
        LOGGER.info("{} online, view distance {}, simulation distance {}", server.getPlayerCount(), step.view, step.simulation);
    }
}
