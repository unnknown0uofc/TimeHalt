# TimeHalt

![Minecraft](https://img.shields.io/badge/Minecraft-26.1.2%20%E2%80%93%2026.4-62B47A)
![Platforms](https://img.shields.io/badge/platform-Paper%20%7C%20Velocity-blue)
![Java](https://img.shields.io/badge/Java-21%2B-orange)
![License](https://img.shields.io/badge/license-GPL--3.0-informational)

Slow the whole world down for one player while everyone else keeps playing at full speed.

You walk, fight and build normally in a world that is ten times slower. Your opponents see nothing but a flash.

Made by **unknown** - [unknownofc.com](https://unknownofc.com/)

## Download

Official builds of TimeHalt are only published by unknown on these pages:

| Where | |
|---|---|
| [GitHub Releases](../../releases) | Every version with its changelog |
| [unknownofc.com](https://unknownofc.com/timehalt) | The author's website |
| [Spigotmc](https://www.spigotmc.org/resources/timehalt.141651/) |  Spigotmc download page |
| [Hangar](https://hangar.papermc.io/Unknown/TimeHalt) | Hangar download page |
| [Modrinth](https://modrinth.com/plugin/timehalt) | Modrinth download page (soon) |
Copies from any other site are not official. They may be changed or out of date.

TimeHalt also needs [PacketEvents](https://modrinth.com/plugin/packetevents).

## What happens

| | What you see | What your opponent sees |
|---|---|---|
| **The world** | Players, mobs, arrows and sounds in slow motion | Everything at normal speed |
| **Your movement** | Normal speed | You stand still, then flash to another place |
| **Your hits** | You hit him where you see him | The damage lands with the next flash, wherever he is by then |
| **Your arrows** | They hang in the air | They appear and fly off when time is back |
| **Abilities of other plugins** | Normal speed | They show up during the flash |

## Features

- **Real damage:** weapon, enchantments, critical hits, attack cooldown, armor and totems all count
- **Works with other plugins and Skript:** lasers, beams and area attacks hit players where you see them
- **The server never slows down:** it keeps running at 20 TPS, only packets decide who sees what
- **Effects:** charge-up, shockwave, a clock under your feet, afterimages, camera zoom and sounds
- **Fully configurable:** duration, cooldown, world speed, effects, sounds and every message
- **Bedrock players** who join through Geyser can use it too

## How it works

The server itself never slows down. TimeHalt holds back the packets that the caster receives about everyone else and replays them slowly, so only his screen runs in slow motion. His opponents get his movement in short bursts, which they see as flashes.

Every hit is measured by the server with all other plugins involved, then stored and dealt during the next flash. While nobody uses the ability, the plugin does next to nothing.

## Requirements

- Minecraft **26.1.2 or newer** (tested against 26.1.2, 26.2, 26.3 and 26.4)
- **Paper** or **Purpur**. Spigot is supported in the code but not tested on a real server yet. Folia is not supported.
- [PacketEvents](https://modrinth.com/plugin/packetevents) **2.15.1 or newer**
- Java 25

## Installation

1. Put `TimeHalt-1.0.0.jar` and PacketEvents into the `plugins` folder.
2. Restart the server.
3. Run `/timehalt give` to get the clock.
4. Right click with the clock to slow down time. Right click again to bring it back early.

## Commands

You can also write `/halt` or `/th` instead of `/timehalt`.

| Command | Permission | What it does |
|---|---|---|
| `/timehalt` | `timehalt.use` | Slow down time, or bring it back if it is already slow |
| `/timehalt give [player]` | `timehalt.admin` | Give the clock to yourself or another player |
| `/timehalt reload` | `timehalt.admin` | Apply your changes to `config.yml` |

## Permissions

| Permission | Default | What it allows |
|---|---|---|
| `timehalt.use` | Operators | Using the ability, with the clock or the command |
| `timehalt.admin` | Operators | Giving the clock and reloading the config |
| `timehalt.bypass-cooldown` | Nobody | Using the ability without waiting |

## Configuration

Everything is in `plugins/TimeHalt/config.yml`. Run `/timehalt reload` after a change.

Write `none` to turn off a sound, the trail particle or the screen effect.

### ability

| Option | Default | What it does |
|---|---|---|
| `duration-seconds` | `5.0` | How long time stays slow, from 0.5 to 60 |
| `cooldown-seconds` | `30` | Waiting time, starts when time is back |
| `world-speed` | `0.1` | `0.1` is ten times slower, `0.2` five times slower, `0` completely frozen |
| `windup-ticks` | `5` | Short charge-up before time slows down, 20 ticks are 1 second |
| `slow-mobs` | `true` | Slow down animals and monsters too |
| `caster-invulnerable` | `true` | No damage from players, mobs and explosions while time is slow. Fire and falling still hurt. |
| `disabled-worlds` | `[]` | Worlds where the ability is blocked, for example `[spawn, lobby]` |

### opponent-view

| Option | Default | What it does |
|---|---|---|
| `mode` | `FLASHES` | `FLASHES` shows you in quick flashes. `END` shows nothing until time is back, then everything happens at once. |
| `flash-every-seconds` | `1.25` | Time between two flashes |
| `follow-victim` | `true` | The flash goes to where the opponent really is |
| `flash-on-block-action` | `true` | Flash when you break or place a block or open something |
| `afterimages` | `true` | Leave short-lived copies of you along the way |
| `trail-particle` | `electric_spark` | Particle trail behind a flash |

### combat and projectiles

| Option | Default | What it does |
|---|---|---|
| `combat.damage-multiplier` | `1.0` | Strength of your stored hits, `2.0` is double damage |
| `combat.other-plugins-hit-what-you-see` | `true` | Abilities of other plugins hit players where you see them |
| `projectiles.hang-in-air` | `true` | Your arrows hang in the air until time is back |

### effects

| Option | Default | What it does |
|---|---|---|
| `screen-effect` | `minecraft:invert` | Also `minecraft:creeper` or `minecraft:spider`. Needs Minecraft 26.3 or newer. |
| `screen-effect-ticks` | `8` | How long the screen effect stays |
| `windup-particles` | `true` | Particles during the charge-up |
| `shockwave` | `true` | Wave of light when time slows down |
| `clock-on-the-ground` | `true` | A clock under your feet that only you can see |
| `camera` | `true` | Wider view while time is slow |
| `strike-particles` | `true` | Particles when you hit someone |
| `sounds` | | Sounds for `start`, `clock`, `stored-hit`, `resume` and `flash`, written as `name volume pitch` |

### item

| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Turn the clock item on or off |
| `material` | `CLOCK` | Which item it is |
| `name`, `lore` | | Its name and description |

### messages

Every text can be changed. Leave one empty (`""`) to hide it.

- Colors: `&a`, `&l` or hex like `&#ffd86b`
- `{bar}`, `{time}` and `{hits}` for the bar on your screen
- `{time}` for the cooldown, `{player}` for player names

## Known limitations

- If animals or monsters vanish or overlap on your screen while time is slow, set `slow-mobs` to `false`. They keep their normal speed then, players are still slowed down.
- While mobs move near you, water and fire run at normal speed on your screen.
- Only one player within 256 blocks can use the ability at a time.
- On Spigot, Bedrock players are only recognized if they join through Floodgate.

## Building from source

Needs JDK 25.

```
./gradlew build
```

The jar ends up in `build/libs`.

| Package | Contents |
|---|---|
| `ability` | Sessions, combat, stored hits and flashes |
| `net` | Packets: the caster's slow view and what opponents see |
| `fx` | Particles, sounds, camera and afterimages |
| `listener` | Bukkit events |
| `config` | Settings and messages |
| `platform` | Differences between Paper and Spigot |

## Bugs and ideas

Open an [issue](../../issues). For a bug, write your server software and version, your PacketEvents version and what you did before it happened.

## License

Copyright (c) 2026 unknown

TimeHalt is free software under the [GNU General Public License v3.0](LICENSE). You may use, change and share it, but every copy or fork has to stay under the same license, keep this copyright notice and come with its source code.

If you publish a fork, please give it a different name, so players can tell it apart from the official TimeHalt.

## Links

- Website: [unknownofc.com](https://unknownofc.com/)
- YouTube: [@Unknownfov](https://www.youtube.com/@Unknownfov)
- TikTok: [@unknown0ofc](https://www.tiktok.com/@unknown0ofc)
- X: [@unknownnofv](https://x.com/unknownnofv)
