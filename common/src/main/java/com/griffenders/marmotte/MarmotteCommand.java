package com.griffenders.marmotte;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;

public final class MarmotteCommand {
    private static final int MAX_CHUNKS = 1024;
    private static final int LISTED = 20;

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("marmotte")
                .requires(Commands.hasPermission(Commands.LEVEL_ADMINS))
                .executes(context -> status(context.getSource()))
                .then(Commands.literal("sleep").executes(context -> sleep(context.getSource())))
                .then(Commands.literal("awake")
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 10080))
                                .executes(context -> awake(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "minutes")))))
                .then(choose("keep", true))
                .then(choose("release", false)
                        .then(Commands.literal("all").executes(context -> releaseAll(context.getSource()))))
                .then(Commands.literal("kept").executes(context -> listKept(context.getSource())))
                .then(Commands.literal("check").executes(context -> check(context.getSource()))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> choose(String name, boolean keep) {
        return Commands.literal(name)
                .executes(context -> around(context.getSource(), 0, keep))
                .then(Commands.argument("radius", IntegerArgumentType.integer(0, 15))
                        .executes(context -> around(context.getSource(), IntegerArgumentType.getInteger(context, "radius"), keep)))
                .then(Commands.literal("area")
                        .then(Commands.argument("from", ColumnPosArgument.columnPos())
                                .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                        .executes(context -> change(context.getSource(),
                                                ColumnPosArgument.getColumnPos(context, "from").toChunkPos(),
                                                ColumnPosArgument.getColumnPos(context, "to").toChunkPos(), keep)))));
    }

    private static int around(CommandSourceStack source, int radius, boolean keep) {
        var center = new ChunkPos(BlockPos.containing(source.getPosition()));
        return change(source, new ChunkPos(center.x - radius, center.z - radius), new ChunkPos(center.x + radius, center.z + radius), keep);
    }

    private static int change(CommandSourceStack source, ChunkPos from, ChunkPos to, boolean keep) {
        long size = (Math.abs((long) to.x - from.x) + 1) * (Math.abs((long) to.z - from.z) + 1);
        if (size > MAX_CHUNKS) {
            source.sendFailure(Component.literal(size + " chunks is too many, " + MAX_CHUNKS + " at most"));
            return 0;
        }
        var kept = KeptChunks.of(source.getServer());
        int changed = kept.set(source.getLevel(), from, to, keep);
        say(source, changed + (keep ? " chunks added, " : " chunks released, ") + kept.count() + " kept running in total");
        return changed;
    }

    private static int releaseAll(CommandSourceStack source) {
        int released = KeptChunks.of(source.getServer()).releaseAll(source.getServer());
        say(source, released + " chunks released");
        return released;
    }

    private static int listKept(CommandSourceStack source) {
        var areas = KeptChunks.of(source.getServer()).areas();
        if (areas.isEmpty()) {
            say(source, "No chunk is kept running");
        }
        for (var area : areas.subList(0, Math.min(areas.size(), LISTED))) {
            say(source, area.dimension().identifier() + ": " + area.chunks() + " chunks, blocks "
                    + area.first().getMinBlockX() + " " + area.first().getMinBlockZ() + " to "
                    + area.last().getMaxBlockX() + " " + area.last().getMaxBlockZ());
        }
        if (areas.size() > LISTED) {
            say(source, "and " + (areas.size() - LISTED) + " more");
        }
        return areas.size();
    }

    private static int status(CommandSourceStack source) {
        Slumber slumber = Marmotte.SLUMBER;
        say(source, switch (slumber.stage()) {
            case AWAKE -> "The world is awake";
            case STANDBY -> "Asleep, dimensions with chunk loaders keep running";
            case FROZEN -> "Asleep, everything is frozen";
        });
        say(source, "Asleep for " + slumber.totalAsleep() / 60_000 + " min since the server started");
        var players = source.getServer().getPlayerList();
        say(source, "View distance " + players.getViewDistance() + ", simulation distance " + players.getSimulationDistance());
        say(source, "Memory needed before any player joins: " + slumber.memory().base()
                + " MB of the " + (Runtime.getRuntime().maxMemory() >> 20) + " MB given to Java");
        int kept = KeptChunks.of(source.getServer()).count();
        if (kept > 0) {
            say(source, "Chunks kept running by command: " + kept);
        }
        int zones = LogoutZones.of(source.getServer()).count();
        if (zones > 0) {
            say(source, "Places kept running after a logout: " + zones);
        }
        say(source, "Memory: " + ProcessMemory.resident() + " MB, last cleanup: " + slumber.memory().lastResult());
        return 1;
    }

    private static int sleep(CommandSourceStack source) {
        if (source.getServer().getPlayerCount() > 0) {
            source.sendFailure(Component.literal("Players are online"));
            return 0;
        }
        Marmotte.SLUMBER.sleepNow();
        say(source, "Going to sleep");
        return 1;
    }

    private static int awake(CommandSourceStack source, int minutes) {
        Marmotte.SLUMBER.stayAwake(minutes);
        say(source, "The world stays awake for " + minutes + " min");
        return 1;
    }

    private static int check(CommandSourceStack source) {
        var problems = Marmotte.SLUMBER.memory().problems();
        problems.forEach(problem -> say(source, problem));
        if (problems.isEmpty()) {
            say(source, "Nothing prevents the memory from being released");
        }
        return problems.size();
    }

    private static void say(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
    }
}
