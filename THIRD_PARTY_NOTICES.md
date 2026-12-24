# Third-party notices

Parts of TripleAddons are adapted from other mods. Every file with something from another mod says so at the top, with its author, its license and a link to the original. This is the full list. The changes to all of them were made by TripleA26 in 2026.

TripleAddons as a whole is under the [GNU GPL v3](LICENSE). The parts below keep their own notices.

## NoammAddons

[NoammAddons](https://github.com/Noamm9/NoammAddons), Copyright (c) 2026, Noamm9 and contributors, under the GNU GPL v3 (GPL-3.0). It is the same license as ours, in [LICENSE](LICENSE).

The party tracking in `util/Party.kt` comes from the `PartyUtils` of Noamm9, with contributions by Haloys and jcnlk.

| File in TripleAddons | What | Original |
| --- | --- | --- |
| `util/Party.kt` | Party tracking adapted from the PartyUtils | [PartyUtils.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/PartyUtils.kt) |
| `util/DungeonState.kt` | Adapted | [LocationUtils.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/location/LocationUtils.kt), [ScoreboardUtils.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/ScoreboardUtils.kt) |
| `dungeon/map/DungeonMap.kt` | Adapted | [HotbarMapScanner.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/handlers/HotbarMapScanner.kt), [DungeonScanner.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/handlers/DungeonScanner.kt), [ScanUtils.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/utils/ScanUtils.kt), [MapUtils.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/utils/MapUtils.kt) |
| `dungeon/map/DungeonMapData.kt` | Adapted | [RoomType.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/core/RoomType.kt), [DoorType.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/core/DoorType.kt), [RoomState.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/core/RoomState.kt) |
| `feature/DungeonScore.kt` | Adapted | [ScoreTracker.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/map/handlers/ScoreTracker.kt) |
| `feature/IHateDiorite.kt` | Adapted | [IHateDiorite.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/IHateDiorite.kt) |
| `feature/EtherwarpGuide.kt` | Adapted | [EtherwarpHelper.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/items/EtherwarpHelper.kt) |
| `gui/TextField.kt` | Adapted | [TextInputHandler.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/ui/utils/TextInputHandler.kt) |
| `dungeon/BossPhases.kt` | Adapted | [RunSplits.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/visual/RunSplits.kt) |
| `dungeon/BossTicks.kt` | Boss timings | [TickTimers.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/TickTimers.kt) |
| `dungeon/BloodClock.kt` | Move times and head textures | [BloodCamp.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/BloodCamp.kt) |
| `dungeon/RelicRace.kt` | Relic and cauldron positions | [WitherRelic.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/enums/WitherRelic.kt) |
| `dungeon/SpringCharge.kt` | Pitches and heights | [SpringBoots.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/visual/SpringBoots.kt) |
| `feature/MaskTimers.kt` | Adapted | [MaskTimers.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/visual/MaskTimers.kt) |
| `feature/SecretSound.kt` | Secret items and skulls | [DungeonUtils.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/DungeonUtils.kt) |
| `feature/BatTracer.kt` | Adapted | [LineBatch.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/render/world/batches/LineBatch.kt), [StarMobESP.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/StarMobESP.kt) |
| `feature/StarMobs.kt` | Adapted | [StarMobESP.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/StarMobESP.kt) |
| `feature/DragonSpawnTimer.kt` | Adapted | [WitherDragonEnum.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/dragons/WitherDragonEnum.kt), [WitherDragons.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/dragons/WitherDragons.kt) |
| `render/TracerRenderTypes.kt` | Adapted | [NoammRenderTypes.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/render/world/NoammRenderTypes.kt) |
| `render/SkyRenderType.kt` | Adapted | [NoammRenderTypes.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/render/world/NoammRenderTypes.kt) |
| `feature/SkyChanger.kt` | Adapted | [TimeChanger.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/misc/TimeChanger.kt) |
| `mixin/MixinSkyRenderer.java` | Adapted | [MixinSkyRenderer.java](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinSkyRenderer.java) |
| `mixin/MixinAttributeTrackSampler.java` | Adapted | [MixinAttributeTrackSampler.java](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinAttributeTrackSampler.java) |
| `mixin/MixinHud.java` | Adapted | [MixinGui.java](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinGui.java) |
| `mixin/MixinScreenEffectRenderer.java` | Adapted | [MixinScreenEffectRenderer.java](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinScreenEffectRenderer.java) |
| `mixin/MixinLevelRenderer.java` | Adapted | [MixinLevelRenderer.java](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinLevelRenderer.java) |
| `render/AlwaysOnTop.kt` | Adapted | [MixinLevelRenderer.java](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/java/com/github/noamm9/mixin/MixinLevelRenderer.java) |
| `mixin/MixinClientCommonPacketListener.java` | Filter of the server pings | [ServerTickFixer.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/ServerTickFixer.kt) |
| `dungeon/puzzle/ThreeWeirdos.kt` | Adapted | [ThreeWeirdosSolver.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/puzzles/ThreeWeirdosSolver.kt) |
| `dungeon/puzzle/Quiz.kt` | Adapted | [QuizSolver.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/puzzles/QuizSolver.kt) |
| `feature/ThornHelper.kt` | Positions of the ring of blocks | [F4Features.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/F4Features.kt) |
| `dungeon/BearClock.kt` | Bear spawn time | [F4Features.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/F4Features.kt) |
| `dungeon/ReviveTimers.kt` | Revive times | [TerracottaTimer.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/TerracottaTimer.kt) |
| `feature/TerracottaTimer.kt` | Adapted | [TerracottaTimer.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/TerracottaTimer.kt) |
| `dungeon/LividColor.kt` | Adapted | [LividSolver.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/LividSolver.kt) |
| `feature/LividSolver.kt` | Adapted | [LividSolver.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/LividSolver.kt) |
| `dungeon/LividShield.kt` | Invincibility time | [LividSolver.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/LividSolver.kt) |
| `feature/puzzle/EntitySolvers.kt` | The same map colors | [TicTacToeSolver.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/dungeon/solvers/puzzles/TicTacToeSolver.kt) |
| `dungeon/DungeonRun.kt` | Chat and tab patterns | [DungeonListener.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/dungeons/DungeonListener.kt) |
| `feature/P3Stats.kt` | Terminal message pattern | [F7Titles.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/F7Titles.kt) |
| `feature/I4Alert.kt` | Platform check | [I4Helper.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/features/impl/floor7/devices/I4Helper.kt) |
| `gui/HudEditorScreen.kt` | Snapping and scaling | [HudEditorScreen.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/ui/hud/HudEditorScreen.kt), [HudElement.kt](https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/ui/hud/HudElement.kt) |
| `dungeon/rooms.json` (resources) | Copied, dungeon room data by Noamm and BLACKUM | [rooms-modern.json](https://github.com/Noamm9/NoammAddons/blob/0c81a23e976a394b682e1e824bb4803294145ac9/rooms-modern.json) |

## Odin

[Odin](https://github.com/odtheking/Odin), Copyright (c) 2025, odtheking, under the BSD 3-Clause License.

| File in TripleAddons | What | Original |
| --- | --- | --- |
| `feature/DungeonScore.kt` | Adapted | [DungeonListener.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/DungeonListener.kt), [DungeonUtils.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/DungeonUtils.kt) |
| `feature/EtherwarpGuide.kt` | Adapted | [Etherwarp.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/render/Etherwarp.kt) |
| `gui/TextField.kt` | Adapted, through NoammAddons | [TextInputHandler.kt](https://github.com/odtheking/OdinFabric/blob/c55825af8b8b1080421cf90f61d5a3bdd5e42f14/src/main/kotlin/com/odtheking/odin/utils/ui/TextInputHandler.kt) |
| `dungeon/BloodClock.kt` | The same head textures | [BloodCamp.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/BloodCamp.kt) |
| `dungeon/SpringCharge.kt` | Pitches and heights | [SpringBoots.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/skyblock/SpringBoots.kt) |
| `feature/SecretSound.kt` | Secret items and skulls | [DungeonUtils.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/DungeonUtils.kt), [EventDispatcher.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/events/EventDispatcher.kt) |
| `feature/DragonSpawnTimer.kt` | Adapted | [WitherDragonsEnum.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/WitherDragonsEnum.kt) |
| `feature/DragonVisuals.kt` | Dragon areas | [WitherDragonsEnum.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/WitherDragonsEnum.kt) |
| `dungeon/puzzle/ThreeWeirdos.kt` | The same sentences | [WeirdosSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/WeirdosSolver.kt) |
| `dungeon/ReviveTimers.kt` | Revive times | [TerracottaTimer.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/TerracottaTimer.kt) |
| `feature/TerracottaTimer.kt` | Adapted | [TerracottaTimer.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/TerracottaTimer.kt) |
| `dungeon/LividColor.kt` | Adapted | [LividSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/LividSolver.kt) |
| `feature/LividSolver.kt` | Adapted | [LividSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/LividSolver.kt) |
| `dungeon/LividShield.kt` | Invincibility time | [LividSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/boss/LividSolver.kt) |
| `feature/puzzle/BlockSolvers.kt` | Adapted | [WaterSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/WaterSolver.kt), [BoulderSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/BoulderSolver.kt), [BeamsSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/BeamsSolver.kt), [TPMazeSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/TPMazeSolver.kt), [QuizSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/QuizSolver.kt) |
| `dungeon/puzzle/WaterBoard.kt` | Adapted | [WaterSolver.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/features/impl/dungeon/puzzlesolvers/WaterSolver.kt) |
| `dungeon/Terminals.kt` | Titles and slot layout | [TerminalTypes.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/skyblock/dungeon/terminals/TerminalTypes.kt) |
| `dungeon/PlayerCard.kt` | Catacombs experience table | [Utils.kt](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/kotlin/com/odtheking/odin/utils/Utils.kt) |
| `dungeon/puzzles.json` (resources) | Copied and converted, Water Board, Creeper Beams and Boulder answers | [water-solutions.json](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/resources/assets/odin/puzzles/water-solutions.json), [creeper-beams-solutions.json](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/resources/assets/odin/puzzles/creeper-beams-solutions.json), [boulder-solutions.json](https://github.com/odtheking/Odin/blob/925f086354c732296fabd362b50d9b74bffef9af/src/main/resources/assets/odin/puzzles/boulder-solutions.json) |

```
BSD 3-Clause License

Copyright (c) 2025, odtheking

Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this
   list of conditions and the following disclaimer.

2. Redistributions in binary form must reproduce the above copyright notice,
   this list of conditions and the following disclaimer in the documentation
   and/or other materials provided with the distribution.

3. Neither the name of the copyright holder nor the names of its
   contributors may be used to endorse or promote products derived from
   this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

## Skyblocker

[Skyblocker](https://github.com/SkyblockerMod/Skyblocker), Copyright (c) the Skyblocker contributors, under the GNU LGPL v3 or later. Text in [licenses/Skyblocker-LGPL-3.0.txt](licenses/Skyblocker-LGPL-3.0.txt).

| File in TripleAddons | What | Original |
| --- | --- | --- |
| `feature/puzzle/EntitySolvers.kt` | Tic Tac Toe reading and Ice Path position | [TicTacToe.java](https://github.com/SkyblockerMod/Skyblocker/blob/a82a6ab47ce2d773e2fc79404b54d01f7ffc2804/src/main/java/de/hysky/skyblocker/skyblock/dungeon/puzzle/TicTacToe.java), [IcePath.java](https://github.com/SkyblockerMod/Skyblocker/blob/a82a6ab47ce2d773e2fc79404b54d01f7ffc2804/src/main/java/de/hysky/skyblocker/skyblock/dungeon/puzzle/IcePath.java) |

## SkyHanni

[SkyHanni](https://github.com/hannibal002/SkyHanni), Copyright (c) the SkyHanni contributors, under the GNU LGPL v2.1. Text in [licenses/SkyHanni-LGPL-2.1.txt](licenses/SkyHanni-LGPL-2.1.txt).

| File in TripleAddons | What | Original |
| --- | --- | --- |
| `feature/AutoKick.kt` | Party message patterns | [PartyApi.kt](https://github.com/hannibal002/SkyHanni/blob/38124de1e7d7b0d8a9188f98e0e63ecdbf142e6c/src/main/java/at/hannibal2/skyhanni/data/PartyApi.kt) |

## IllegalMap

[IllegalMap](https://github.com/UnclaimedBloom6/IllegalMap), Copyright (c) 2024 UnclaimedBloom6, under the MIT License.

| File in TripleAddons | What | Original |
| --- | --- | --- |
| `dungeon/map/DungeonMap.kt` | Ideas for the map | [IllegalMap](https://github.com/UnclaimedBloom6/IllegalMap/tree/e7f96e8fe2674043c08951b4f0f46baff8621419) |

```
MIT License

Copyright (c) 2024 UnclaimedBloom6

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Quiz answers

The questions and answers in `dungeon/quiz.json` are the ones of the game. The list was put together with the [Hypixel SkyBlock Wiki](https://hypixelskyblock.minecraft.wiki), and most of the questions are also in the lists of Odin and NoammAddons.
