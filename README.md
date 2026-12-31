# Marmot

NeoForge and Fabric mod. Puts a dedicated server to sleep when nobody is online: the world stops ticking and the RAM goes back to the system. It wakes up when a player joins.

Only needed on the server.

Download: [CurseForge](https://www.curseforge.com/minecraft/mc-mods/marmot)

| Minecraft | NeoForge | Fabric |
|---|---|---|
| 1.21.11 | yes | yes |
| 1.21.1 | yes | yes |
| 1.20.1 | no | yes |

Each Minecraft version has its own branch, `main` is 1.21.1.

On Fabric, [Fabric API](https://modrinth.com/mod/fabric-api) is required.

## How it works

Five minutes after the last player leaves, the world is saved and frozen. The server stays in the server list, and pings don't wake it up.

If chunks are force-loaded by a chunk loader, the dimensions they are in keep running and the rest sleeps. Set `chunk_loaders = "FREEZE"` to stop everything anyway.

RAM and CPU with nobody online, on a NeoForge 1.21.1 server with about 400 mods (Create, Aeronautics), 8 GB allocated, Linux, Java 25:

![RAM and CPU usage](logo/performance.png)

[Watch the video](https://youtu.be/eHU-ocPMaTI) (51 seconds)

| | RAM | CPU (one core) |
|---|---|---|
| Awake | 4.3 GB | 34% |
| Asleep, 25 chunks loaded | 2.7 GB | 23% |
| Asleep, 121 chunks loaded | 2.7 GB | 16% |
| Asleep, fully frozen | 84 MB | 4% |

When everything is frozen, the memory is moved to swap (Linux) or the page file (Windows). It used 4.2 GB of swap here. The RAM goes back up a bit over time, then gets cleaned again.

## Setup

- Have enough free swap for what your server really uses. Without it the world still freezes, but the RAM stays around 4 GB on the server above.
- Use a low `-Xms` (`-Xms1G` for example) and remove `-XX:+DisableExplicitGC`.
- Run `/marmot check` to see if something is wrong.

Only tested with G1, the default garbage collector.

Minecraft pauses empty servers by itself since 1.21.2, chunk loaders included. Marmot replaces that pause while `sleep.enabled` is on.

## Commands

Op level 3.

| Command | |
|---|---|
| `/marmot` | State, distances and memory |
| `/marmot check` | What prevents the RAM from being released |
| `/marmot sleep` | Sleep now |
| `/marmot awake <minutes>` | Don't sleep for a while |
| `/marmot keep [radius]` | Keep the chunks around you running |
| `/marmot keep area <x z> <x z>` | Same between two points, 1024 chunks max |
| `/marmot release [radius]` | Stop keeping them, also `release area` and `release all` |
| `/marmot kept` | List the kept chunks |

## Config

`config/marmot/server.toml`, reloaded when you save it. The main options:

| Option | Default | |
|---|---|---|
| `sleep.delay_seconds` | `300` | Time without players before sleeping |
| `sleep.chunk_loaders` | `KEEP_RUNNING` | or `FREEZE` |
| `sleep.time_of_day` | `STOP` | `CATCH_UP` skips the time spent asleep |
| `sleep.server_list_message` | `Asleep: joining can take up to 30 seconds` | Empty to disable |
| `distances.mode` | `OFF` | `AUTO` (from the allocated RAM) or `STEPS` |
| `distances.steps` | `1:12:8`, `3:10:6`, `5:8:5` | players:view:simulation |
| `logout.enabled` | `false` | Keep the chunks where a player logged out running |
| `logout.radius` | `5` | |
| `logout.keep_hours` | `24` | `0` for no limit |
| `memory.deep_sleep` | `true` | Move the memory to swap when frozen |

`AUTO` never goes above the distances in `server.properties`. Lowering the simulation distance can stop farms that are far from players.

## Notes

- Crops and machines don't catch up after a freeze.
- `/forceload` keeps machines running but not crops, `/marmot keep` does both.
- Each full freeze writes a few GB to the disk. Raise `delay_seconds` or disable `deep_sleep` if your server empties very often.
- Works with BlueMap and SimpleBackups. If Dynamic Performance is installed, it handles the distances instead of Marmot.
- Not tested on macOS.

## Building

`./gradlew build` with Java 21, the jar is in `build/libs`.

## License

LGPL-3.0
