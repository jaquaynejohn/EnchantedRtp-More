# EnchantedRtp&more (Fabric, Minecraft 26.3)

Server-side Fabric mod: **players do not need to install anything.**

| Command | What it does |
|---|---|
| `/rtp` | Chest menu: grass block = Overworld, netherite block = Nether, end stone = End outer islands. Click one, then pick a **1k / 10k / 100k** radius. Items can't be taken out. |
| `/rtpq` | Join / leave the duel queue. Two queued players are RTP'd into the Overworld and fight. Loser drops their loot. |
| `/tpa <player>` `/tpahere <player>` | Send a teleport request. |
| `/tpaccept [player]` `/tpdeny [player]` `/tpcancel` | Answer or cancel requests (also clickable in chat). |

## Build
Requires **Java 25** and **Gradle 9.6** (Minecraft 26.3, Fabric Loom 1.17, Loader 0.19.5).

    gradle wrapper --gradle-version 9.6.0   # once, creates ./gradlew
    ./gradlew build

The jar is `build/libs/enchantedrtp-1.0.0.jar`. Put it in your server's `mods` folder
together with **Fabric API 26.3**.

If Gradle can't resolve a version, check https://fabricmc.net/develop and update
`gradle.properties` (`loom_version`, `fabric_version`).

## Config
`config/enchantedrtp.json` is created on first start (radii, cooldowns, duel and TPA timers).
Duels rely on vanilla death drops, so keep the `keepInventory` gamerule **off**.
