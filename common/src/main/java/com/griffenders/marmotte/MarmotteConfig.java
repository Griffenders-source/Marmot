package com.griffenders.marmotte;

import com.griffenders.marmotte.ConfigFile.Option;

import java.util.List;

final class MarmotteConfig {
    enum ChunkLoaders { KEEP_RUNNING, FREEZE }

    enum Clock { STOP, CATCH_UP }

    enum DistanceMode { OFF, AUTO, STEPS }

    static final ConfigFile FILE = new ConfigFile();

    static final Option<Boolean> SLEEP = FILE.section("sleep")
            .flag("enabled", true, "Put the world to sleep when nobody is online");
    static final Option<Integer> DELAY = FILE
            .number("delay_seconds", 300, 5, 86400, "Seconds without players before the world falls asleep");
    static final Option<ChunkLoaders> CHUNK_LOADERS = FILE.choice("chunk_loaders", ChunkLoaders.KEEP_RUNNING,
            "KEEP_RUNNING: dimensions with force-loaded chunks keep ticking, the others stop",
            "FREEZE: everything stops, chunk loaders included");
    static final Option<Clock> CLOCK = FILE.choice("time_of_day", Clock.STOP,
            "STOP: the time of day waits for the players",
            "CATCH_UP: the time of day skips ahead on wake-up. Crops and machines never catch up");
    static final Option<String> ASLEEP_MESSAGE = FILE.text("server_list_message", "Asleep: joining can take up to 30 seconds",
            "Second line in the server list while the world sleeps, empty to leave the list alone");

    static final Option<DistanceMode> DISTANCES = FILE.section("distances").choice("mode", DistanceMode.OFF,
            "Change the view and simulation distances with the number of players",
            "OFF: server.properties",
            "AUTO: as far as the memory given to the server (-Xmx) allows, never beyond server.properties",
            "STEPS: the list below");
    static final Option<Integer> MIN_VIEW = FILE
            .number("auto_minimum_view", 6, 2, 32, "AUTO never goes below this view distance");
    static final Option<Integer> DISTANCES_DELAY = FILE
            .number("delay_seconds", 60, 0, 3600, "Seconds the number of players must hold before a change");
    static final Option<List<String>> STEPS = FILE.list("steps", List.of("1:12:8", "3:10:6", "5:8:5"), Distances::isValid,
            "players:view:simulation, from that number of players on",
            "Below the first step, server.properties applies");

    static final Option<Boolean> LOGOUT = FILE.section("logout").flag("enabled", false,
            "Keep the chunks around the place where a player logged out running, like a chunk loader",
            "The server cannot freeze completely while such a place exists");
    static final Option<Integer> LOGOUT_RADIUS = FILE
            .number("radius", 5, 0, 16, "Chunks in every direction: 5 is a square of 11 x 11 chunks");
    static final Option<Integer> LOGOUT_HOURS = FILE.number("keep_hours", 24, 0, 8760,
            "Real hours before the place is unloaded if the player does not come back, 0 for no limit");

    static final Option<Boolean> RELEASE_MEMORY = FILE.section("memory")
            .flag("enabled", true, "Give unused memory back to the system while the world sleeps");
    static final Option<Integer> REPEAT = FILE.number("repeat_minutes", 60, 0, 1440,
            "Minutes between two cleanups while chunk loaders keep the world running, 0 for only one");
    static final Option<Boolean> DEEP_SLEEP = FILE.flag("deep_sleep", true,
            "When everything is frozen, move the server's memory to the swap space on disk",
            "Needs enough free swap (Linux) or page file (Windows)");
    static final Option<Integer> DEEP_SLEEP_LIMIT = FILE.number("deep_sleep_limit_mb", 0, 0, 1048576,
            "Do it again when the sleeping server grows past this many megabytes",
            "0: a quarter of what the server needs, whatever its size");
}
