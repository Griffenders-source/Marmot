package com.griffenders.marmotte;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

final class MarmotteConfig {
    enum ChunkLoaders { KEEP_RUNNING, FREEZE }

    enum Clock { STOP, CATCH_UP }

    enum DistanceMode { OFF, AUTO, STEPS }

    static final ModConfigSpec SPEC;

    static final ModConfigSpec.BooleanValue SLEEP;
    static final ModConfigSpec.IntValue DELAY;
    static final ModConfigSpec.EnumValue<ChunkLoaders> CHUNK_LOADERS;
    static final ModConfigSpec.EnumValue<Clock> CLOCK;
    static final ModConfigSpec.ConfigValue<String> ASLEEP_MESSAGE;

    static final ModConfigSpec.EnumValue<DistanceMode> DISTANCES;
    static final ModConfigSpec.IntValue MIN_VIEW;
    static final ModConfigSpec.IntValue DISTANCES_DELAY;
    static final ModConfigSpec.ConfigValue<List<? extends String>> STEPS;

    static final ModConfigSpec.BooleanValue LOGOUT;
    static final ModConfigSpec.IntValue LOGOUT_RADIUS;
    static final ModConfigSpec.IntValue LOGOUT_HOURS;

    static final ModConfigSpec.BooleanValue RELEASE_MEMORY;
    static final ModConfigSpec.IntValue REPEAT;
    static final ModConfigSpec.BooleanValue DEEP_SLEEP;
    static final ModConfigSpec.IntValue DEEP_SLEEP_LIMIT;

    static {
        var builder = new ModConfigSpec.Builder();

        builder.push("sleep");
        SLEEP = builder.comment("Put the world to sleep when nobody is online").define("enabled", true);
        DELAY = builder.comment("Seconds without players before the world falls asleep")
                .defineInRange("delay_seconds", 300, 5, 86400);
        CHUNK_LOADERS = builder.comment(
                        "KEEP_RUNNING: dimensions with force-loaded chunks keep ticking, the others stop",
                        "FREEZE: everything stops, chunk loaders included")
                .defineEnum("chunk_loaders", ChunkLoaders.KEEP_RUNNING);
        CLOCK = builder.comment("STOP: the time of day waits for the players",
                        "CATCH_UP: the time of day skips ahead on wake-up. Crops and machines never catch up")
                .defineEnum("time_of_day", Clock.STOP);
        ASLEEP_MESSAGE = builder.comment("Second line in the server list while the world sleeps, empty to leave the list alone")
                .define("server_list_message", "Asleep: joining can take up to 30 seconds");
        builder.pop();

        builder.push("distances");
        DISTANCES = builder.comment(
                        "Change the view and simulation distances with the number of players",
                        "OFF: server.properties",
                        "AUTO: as far as the memory given to the server (-Xmx) allows, never beyond server.properties",
                        "STEPS: the list below")
                .defineEnum("mode", DistanceMode.OFF);
        MIN_VIEW = builder.comment("AUTO never goes below this view distance")
                .defineInRange("auto_minimum_view", 6, 2, 32);
        DISTANCES_DELAY = builder.comment("Seconds the number of players must hold before a change")
                .defineInRange("delay_seconds", 60, 0, 3600);
        STEPS = builder.comment("players:view:simulation, from that number of players on",
                        "Below the first step, server.properties applies")
                .defineListAllowEmpty("steps", List.of("1:12:8", "3:10:6", "5:8:5"), () -> "1:10:8", Distances::isValid);
        builder.pop();

        builder.push("logout");
        LOGOUT = builder.comment("Keep the chunks around the place where a player logged out running, like a chunk loader",
                        "The server cannot freeze completely while such a place exists")
                .define("enabled", false);
        LOGOUT_RADIUS = builder.comment("Chunks in every direction: 5 is a square of 11 x 11 chunks")
                .defineInRange("radius", 5, 0, 16);
        LOGOUT_HOURS = builder.comment("Real hours before the place is unloaded if the player does not come back, 0 for no limit")
                .defineInRange("keep_hours", 24, 0, 8760);
        builder.pop();

        builder.push("memory");
        RELEASE_MEMORY = builder.comment("Give unused memory back to the system while the world sleeps")
                .define("enabled", true);
        REPEAT = builder.comment("Minutes between two cleanups while chunk loaders keep the world running, 0 for only one")
                .defineInRange("repeat_minutes", 60, 0, 1440);
        DEEP_SLEEP = builder.comment("When everything is frozen, move the server's memory to the swap space on disk",
                        "Needs enough free swap (Linux) or page file (Windows)")
                .define("deep_sleep", true);
        DEEP_SLEEP_LIMIT = builder.comment("Do it again when the sleeping server grows past this many megabytes",
                        "0: a quarter of what the server needs, whatever its size")
                .defineInRange("deep_sleep_limit_mb", 0, 0, 1048576);
        builder.pop();

        SPEC = builder.build();
    }
}
