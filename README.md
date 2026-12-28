# Marmotte

A server-side NeoForge mod for Minecraft 1.21.1 that puts a dedicated server to sleep when nobody
is online: the world stops, the processor rests and the memory goes back to the system. The first
player who joins wakes it up.

Players install nothing. Marmotte adds no blocks, items or registry entries.

## What it does

- **Freeze**: five minutes after the last player leaves (configurable), the world is saved and
  stops ticking. Time, mobs, crops, machines and the other mods wait. The server stays in the
  server list, and only a player who is allowed in wakes it up, not pings or bots.
- **Memory**: the heap is shrunk and handed back to the system. In a full freeze, what is left is
  moved to the swap space (Linux) or the page file (Windows).
- **Standby**: if chunks are force-loaded by a chunk loader, the dimensions they are in keep
  running, crops and machines included. The rest of the world sleeps. Set
  `chunk_loaders = "FREEZE"` to stop everything anyway.
- **Kept chunks**: `/marmotte keep` keeps an area running without any chunk loader.
- **Logout areas** (off by default): the chunks around the place where a player logged out keep
  running until they come back, or for 24 hours.
- **Distances** (off by default): view and simulation distances that follow the number of players
  and the memory given to the server.

## Measurements

One server, 8 GB given to Java, a modpack of about 400 mods with Create and Aeronautics, on
Linux with Java 25. Nobody online, 25 to 30 seconds of measurement for each state.

| State | Memory in RAM | Processor (one core) |
|---|---|---|
| Awake | about 4.3 GB | 34 % |
| Standby, 25 chunks with machines | 2.7 GB | 23 % |
| Standby, 121 chunks with machines | 2.7 GB | 16 % |
| Full freeze | 84 MB | 4 % |

The memory of a frozen server is on the disk, not gone: 4.2 GB of swap were used here. It creeps
back up between two cleanups, usually to a few hundred MB. Joining the sleeping server took about
four seconds. Your numbers will differ.

## Requirements

- A dedicated server. The mod does nothing in single player.
- For the full effect, free swap space at least as large as what the server really uses (about
  4 GB above). Without it, Marmotte still freezes the world and shrinks the heap: the same server
  then stays around 4 GB.
- Startup flags: keep `-Xms` low (1G for example), the heap never shrinks below it, and remove
  `-XX:+DisableExplicitGC`. `/marmotte check` tells what is in the way.
- G1 is the only garbage collector tested.

Many hosting companies give no swap to their servers and charge for the memory reserved, not the
memory used. There, expect less processor use but no smaller bill.

Falling asleep writes a few GB to the disk. On a server that goes to sleep dozens of times a day,
raise `delay_seconds` or set `deep_sleep = false`.

## Commands

For operators (level 3).

| Command | |
|---|---|
| `/marmotte` | State, distances, memory |
| `/marmotte check` | Settings that keep the memory from being released |
| `/marmotte sleep` | Sleep now, refused while players are online |
| `/marmotte awake <minutes>` | Stay awake for a while, to pregenerate chunks for example |
| `/marmotte keep [radius]` | Keep the chunk you stand in running, and those around it |
| `/marmotte keep area <x z> <x z>` | Keep everything between two points running, 1024 chunks at most |
| `/marmotte release [radius]`, `release area <x z> <x z>`, `release all` | Undo it |
| `/marmotte kept` | List the areas kept running |

## Configuration

`config/marmotte/server.toml`, reloaded as soon as it is saved. Every option is explained in the
file.

| Option | Default | |
|---|---|---|
| `sleep.delay_seconds` | `300` | Time without players before sleeping |
| `sleep.chunk_loaders` | `KEEP_RUNNING` | or `FREEZE` |
| `sleep.time_of_day` | `STOP` | `CATCH_UP` moves the clock forward on wake-up |
| `sleep.server_list_message` | `Asleep: joining can take up to 30 seconds` | Empty to hide it |
| `distances.mode` | `OFF` | `AUTO` or `STEPS` |
| `distances.auto_minimum_view` | `6` | |
| `distances.steps` | `1:12:8`, `3:10:6`, `5:8:5` | players:view:simulation |
| `logout.enabled` | `false` | |
| `logout.radius` | `5` | Chunks in every direction |
| `logout.keep_hours` | `24` | `0` for no limit |
| `memory.enabled` | `true` | |
| `memory.deep_sleep` | `true` | Use the swap space in a full freeze |

`AUTO` only ever lowers the distances of `server.properties`. A lower simulation distance can stop
farms that are far from every player, which is why it is off by default.

## Good to know

- Crops and machines never catch up on the time spent frozen.
- The vanilla `/forceload` keeps machines running but not crops. `/marmotte keep` does both.
- Other mods' background threads keep working while the world is frozen. BlueMap 5.7 (render and
  web map) and SimpleBackups 4.0.21 (a backup in progress) were tested.
- With Dynamic Performance installed, Marmotte leaves the distances to it.
- Deep sleep works on Linux and Windows. It was never tried on macOS.

## Building

`./gradlew build`, with Java 21. The jar is in `build/libs`.

## License

LGPL-3.0, see `LICENSE` (and `COPYING` for the GPL it builds on).
