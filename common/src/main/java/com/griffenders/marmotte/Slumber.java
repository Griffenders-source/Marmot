package com.griffenders.marmotte;

import com.griffenders.marmotte.MarmotteConfig.ChunkLoaders;
import com.griffenders.marmotte.MarmotteConfig.Clock;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.util.Util;
import net.minecraft.network.PacketListener;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.world.level.gamerules.GameRules;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Slumber {
    enum Stage { AWAKE, STANDBY, FROZEN }

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long MINUTE = 60_000;
    private static final long MEMORY_CHECK = 30_000;

    private final Memory memory = new Memory();
    private final Set<ServerLevel> running = new HashSet<>();

    private Stage stage = Stage.AWAKE;
    private long emptySince = -1;
    private long keepAwakeUntil;
    private long asleepSince;
    private long lastForcedChunk;
    private long nextMemoryPass;
    private long totalAsleep;
    private long nextLook;
    private long lastTick;
    private long nextConfigCheck;
    private long missedDayTime;

    /** Returns true when the rest of the server tick must be skipped. */
    public boolean tick(DedicatedServer server) {
        long now = Util.getMillis();
        if (now >= nextConfigCheck) {
            nextConfigCheck = now + 2000;
            MarmotteConfig.FILE.refresh();
        }
        if (emptySince < 0 || someoneIsHere(server)) {
            emptySince = now;
        }
        boolean shouldSleep = MarmotteConfig.SLEEP.get()
                && now >= keepAwakeUntil
                && now - emptySince >= MarmotteConfig.DELAY.get() * 1000L;

        if (!shouldSleep) {
            if (stage != Stage.AWAKE) {
                wake(server, now);
            }
            return false;
        }
        if (stage == Stage.AWAKE) {
            asleepSince = now;
            lastTick = now;
            lastForcedChunk = 0;
            server.saveEverything(true, true, false);
        }
        if (stage == Stage.AWAKE || now >= nextLook) {
            nextLook = now + 1000;
            settle(server, now);
        }
        if (now >= nextMemoryPass) {
            memoryPass(now);
        }
        if (!running.contains(server.overworld())) {
            missedDayTime += now - lastTick;
        }
        lastTick = now;
        return stage == Stage.FROZEN;
    }

    public ServerLevel[] runningLevels(ServerLevel[] levels) {
        if (stage != Stage.STANDBY) {
            return levels;
        }
        return Arrays.stream(levels).filter(running::contains).toArray(ServerLevel[]::new);
    }

    public Iterable<ServerLevel> runningLevels(Iterable<ServerLevel> levels) {
        return stage == Stage.STANDBY ? List.copyOf(running) : levels;
    }

    /** Adds the message for sleeping servers under the first line shown in the server list. */
    public ServerStatus describe(ServerStatus status) {
        String message = MarmotteConfig.ASLEEP_MESSAGE.get();
        if (status == null || stage == Stage.AWAKE || message.isBlank()) {
            return status;
        }
        String firstLine = status.description().getString().lines().findFirst().orElse("");
        var description = Component.literal(firstLine + "\n").append(Component.literal(message).withStyle(ChatFormatting.GRAY));
        return Marmotte.loader.describe(status, description);
    }

    /** Vanilla pauses an empty server after a minute, chunk loaders included. */
    public int vanillaPause(int seconds) {
        return MarmotteConfig.SLEEP.get() ? 0 : seconds;
    }

    void sleepNow() {
        keepAwakeUntil = 0;
        emptySince = Util.getMillis() - MarmotteConfig.DELAY.get() * 1000L;
    }

    void stayAwake(int minutes) {
        keepAwakeUntil = Util.getMillis() + minutes * MINUTE;
    }

    Stage stage() {
        return stage;
    }

    Memory memory() {
        return memory;
    }

    long totalAsleep() {
        return stage == Stage.AWAKE ? totalAsleep : totalAsleep + Util.getMillis() - asleepSince;
    }

    // login attempts do not count: the listener only changes once the player is authenticated and allowed in
    private static boolean someoneIsHere(MinecraftServer server) {
        if (server.getPlayerCount() > 0) {
            return true;
        }
        var connections = server.getConnection().getConnections();
        synchronized (connections) {
            for (var connection : connections) {
                PacketListener listener = connection.getPacketListener();
                if (listener instanceof ServerCommonPacketListenerImpl && connection.isConnected()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void settle(MinecraftServer server, long now) {
        Set<ServerLevel> forced = new HashSet<>();
        boolean keepRunning = MarmotteConfig.CHUNK_LOADERS.get() == ChunkLoaders.KEEP_RUNNING;
        if (keepRunning) {
            for (ServerLevel level : server.getAllLevels()) {
                if (Marmotte.loader.hasForcedChunks(level)) {
                    forced.add(level);
                }
            }
        }
        if (!forced.isEmpty()) {
            lastForcedChunk = now;
        } else if (keepRunning && stage == Stage.STANDBY && now - lastForcedChunk < MINUTE) {
            // some machines force their chunks on and off
            return;
        }
        running.clear();
        running.addAll(forced);

        Stage next = forced.isEmpty() ? Stage.FROZEN : Stage.STANDBY;
        if (next != stage) {
            if (stage == Stage.FROZEN) {
                memory.wake();
            }
            stage = next;
            nextMemoryPass = now;
            LOGGER.info(next == Stage.FROZEN
                    ? "Nobody online, the world is frozen"
                    : "Nobody online, only dimensions with chunk loaders keep running");
        }
    }

    private void memoryPass(long now) {
        nextMemoryPass = Long.MAX_VALUE;
        if (!MarmotteConfig.RELEASE_MEMORY.get()) {
            return;
        }
        if (stage == Stage.STANDBY) {
            memory.shrink();
            if (MarmotteConfig.REPEAT.get() > 0) {
                nextMemoryPass = now + MarmotteConfig.REPEAT.get() * MINUTE;
            }
        } else if (MarmotteConfig.DEEP_SLEEP.get()) {
            memory.sleep(MarmotteConfig.DEEP_SLEEP_LIMIT.get());
            nextMemoryPass = now + MEMORY_CHECK;
        } else {
            memory.shrink();
        }
    }

    private void wake(MinecraftServer server, long now) {
        stage = Stage.AWAKE;
        running.clear();
        totalAsleep += now - asleepSince;
        nextMemoryPass = 0;
        memory.wake();

        ServerLevel overworld = server.overworld();
        if (MarmotteConfig.CLOCK.get() == Clock.CATCH_UP && overworld.getGameRules().get(GameRules.ADVANCE_TIME)) {
            overworld.setDayTime(overworld.getDayTime() + missedDayTime / 50);
        }
        missedDayTime = 0;
        LOGGER.info("The world wakes up after {} min", (now - asleepSince) / MINUTE);
    }
}
