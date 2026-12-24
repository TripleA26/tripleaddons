package dev.triplea.addons.command

import dev.triplea.addons.feature.CapeReviews
import dev.triplea.addons.feature.DungeonQol
import dev.triplea.addons.feature.StarMobs
import dev.triplea.addons.feature.MageBeam
import dev.triplea.addons.feature.MaskTimers
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import dev.triplea.addons.Edition
import dev.triplea.addons.config.AddonsConfig
import dev.triplea.addons.config.AddonsConfig.AddResult
import dev.triplea.addons.config.BlacklistText
import dev.triplea.addons.feature.AstralSky
import dev.triplea.addons.data.LookServer
import dev.triplea.addons.feature.AutoRequeue
import dev.triplea.addons.feature.PlayerInfo
import dev.triplea.addons.feature.DragonSpawnTimer
import dev.triplea.addons.feature.I4Alert
import dev.triplea.addons.feature.PartyDisband
import dev.triplea.addons.feature.P3Stats
import dev.triplea.addons.feature.RunSplits
import dev.triplea.addons.feature.SharedLooks
import dev.triplea.addons.feature.SkyImages
import dev.triplea.addons.gui.AddonsScreen
import dev.triplea.addons.gui.ShareScreen
import dev.triplea.addons.gui.HudEditorScreen
import dev.triplea.addons.util.Chat
import dev.triplea.addons.util.CommandQueue
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

private typealias Ctx = CommandContext<FabricClientCommandSource>

/**
 * /ta
 *   (no args)               opens the GUI
 *   add <name> [reason]     adds a player to the blacklist
 *   remove <name>           removes a player
 *   list                    prints the blacklist in chat
 *   blacklist copy          copies your blacklist, to paste it to somebody
 *   blacklist import        opens the menu with the blacklist you have copied, to add it to yours
 *   message [text|reset]    shows/changes the message sent before the kick ({name}, {reason})
 *   mycape                  opens the menu in Your cape
 *   access                  (only the author) who has access, access give/take <name> <what>, access code, access logout
 *   toggle                  enables/disables the auto-kick
 *   faces                   lists the chat faces, to click
 *   greeter                 enables/disables the Party Finder greeter
 *   greeter message [text|reset]   shows/changes the greeting ({name}, {class}, {level})
 *   farewell                enables/disables the end-of-run farewell
 *   farewell message [text|reset]  shows/changes the farewell message
 *   astral                  enables/disables the astral (starry nebula) sky
 *   astral boss <off|p2|all>   astral sky in the dungeon boss: never / only F7 phase 2 (default) / whole boss
 *   astral palette <teal|blue|purple|aurora|storm|galaxy|nebula>, astral planet, astral image [file|off], astral folder, astral rotate <deg>, astral nebula <0-100>, astral stars <0-100>, astral twinkle, astral plane [-40..40|reset], astral relock, astral debug
 *   diorite                 enables/disables "I hate diorite" (F7 P2 pillars)
 *   starred                 enables/disables the starred mobs highlight (starred debug = what it found)
 *   bats                    enables/disables the dungeon bat tracer
 *   bats range <blocks>     max distance of the bat tracer (5-100)
 *   bats visible            only bats with a clear line of sight (on/off, cheater version)
 *   bats line               shows/hides the tracer line
 *   bats highlight          shows/hides the glow outline of bats
 *   bats color <RRGGBB>     color of the line and the highlight
 *   bats debug              prints why bats are or aren't drawn
 *   requeue                 starts the same floor again (requeue <seconds> = how long the automatic one waits, requeue cancel / wait = for its countdown)
 *   player <name>           dungeon data of a player, and your runs together
 *   invite <name>           invites a player to the party
 *   fu                      says "!pt" in party chat and disbands the party once it is transferred to you
 *   debug                   prints what the mod thinks about your location (dungeon, floor, F7 phase)
 *   run                     prints the current run: state, splits, team
 *   profit                  drops, costs and profit per hour of the Catacombs (profit new = new session)
 *   pb [floor]              your PB on a floor (current / last one if not given), its splits and your sum of best
 *   runs [floor]            your last 10 runs on a floor (time vs PB, score, deaths)
 *   splits compare          live splits compare against your PB run or your best segments
 *   splits chat             a chat line on every split with the difference
 */
object AddonsCommands {

    /** The chat screen closes right after a command runs, so the GUI is opened on the next tick. */
    private var openGuiNextTick = false
    private var openHudEditorNextTick = false
    private var openProfitNextTick = false
    private var openTerminalsNextTick = false

    fun init() {
        ClientTickEvents.END_CLIENT_TICK.register { mc ->
            if (openGuiNextTick) {
                openGuiNextTick = false
                mc.gui.setScreen(AddonsScreen())
            }
            if (openProfitNextTick) {
                openProfitNextTick = false
                mc.gui.setScreen(dev.triplea.addons.gui.ProfitScreen())
            }
            if (openTerminalsNextTick) {
                openTerminalsNextTick = false
                dev.triplea.addons.gui.TerminalPractice.open(null)
            }
            if (openHudEditorNextTick) {
                openHudEditorNextTick = false
                mc.gui.setScreen(HudEditorScreen())
            }
        }

        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            val root = literal("ta")
                .executes { openGui() }
                .then(literal("gui").executes { openGui() })
                .then(
                    literal("add").then(
                        name().executes { add(it, "") }
                            .then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                                    "reason", StringArgumentType.greedyString(),
                                ).executes { add(it, StringArgumentType.getString(it, "reason")) },
                            ),
                    ),
                )
                .then(
                    literal("remove").then(
                        name().suggests { _, builder ->
                            AddonsConfig.data.blacklist.forEach { builder.suggest(it.name) }
                            builder.buildFuture()
                        }.executes { remove(it) },
                    ),
                )
                .then(
                    literal("message")
                        .executes { showMessage() }
                        .then(literal("reset").executes { resetMessage() })
                        .then(
                            RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                                "text", StringArgumentType.greedyString(),
                            ).executes { setMessage(StringArgumentType.getString(it, "text")) },
                        ),
                )
                .then(
                    messageFeature(
                        "greeter", ::toggleGreeter, ::showGreeterMessage, ::setGreeterMessage, ::resetGreeterMessage,
                    ),
                )
                .then(
                    messageFeature(
                        "farewell", ::toggleFarewell, ::showFarewellMessage, ::setFarewellMessage, ::resetFarewellMessage,
                    ),
                )
                .then(
                    literal("requeue").executes { AutoRequeue.now(); 1 }
                        .then(literal("cancel").executes { AutoRequeue.cancel("you cancelled it"); 1 })
                        .then(literal("wait").executes { AutoRequeue.waitMore(); 1 })
                        .then(RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>("seconds", IntegerArgumentType.integer(1, AutoRequeue.MAX_SECONDS))
                            .executes { setRequeueDelay(IntegerArgumentType.getInteger(it, "seconds")) }),
                )
                .then(literal("invite").then(name().executes { CommandQueue.add("party invite " + StringArgumentType.getString(it, "name")); 1 }))
                .then(literal("faces").executes { listFaces() })
                .then(literal("list").executes { list() })
                .then(
                    literal("blacklist").executes { AddonsScreen.show("PARTY", AddonsScreen.BLACKLIST_FOLDER); openGui() }
                        .then(literal("copy").executes { copyBlacklist() })
                        .then(literal("import").executes { AddonsScreen.importBlacklist(); openGui() }),
                )
                .then(literal("share").executes { Minecraft.getInstance().let { mc -> mc.schedule { mc.gui.setScreen(ShareScreen()) } }; 1 })
                .then(literal("mycape").executes { AddonsScreen.show("VISUAL", AddonsScreen.CAPE_FOLDER); openGui() })
                .then(literal("capes").requires { CapeReviews.mine }.executes { AddonsScreen.show("VISUAL", AddonsScreen.REVIEW_FOLDER); openGui() })
                .then(accessCommands())
                .then(literal("toggle").executes { toggle() })
                .then(literal("diorite").executes { toggleDiorite() })
                .then(literal("debug").executes { debugLocation() })
                .then(
                    literal("pb").executes { RunSplits.printPb(null) }
                        .then(floorArg().executes { RunSplits.printPb(StringArgumentType.getString(it, "floor")) }),
                )
                .then(
                    literal("runs").executes { RunSplits.printRuns(null) }
                        .then(literal("clean").executes { DungeonQol.clean(AddonsConfig.data.runCleanKeep, 0); 1 }
                            .then(RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>("keep", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 10000))
                                .executes { DungeonQol.clean(com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(it, "keep"), 0); 1 }))
                        .then(literal("undo").executes { DungeonQol.undo(); 1 })
                        .then(floorArg().executes { RunSplits.printRuns(StringArgumentType.getString(it, "floor")) }),
                )
                .then(
                    literal("splits")
                        .then(literal("compare").executes { toggleSplitsCompare() })
                        .then(literal("chat").executes { toggleSplitsChat() }),
                )
                .then(literal("player").then(
                    RequiredArgumentBuilder.argument<FabricClientCommandSource, String>("name", StringArgumentType.word())
                        .executes {
                            val name = StringArgumentType.getString(it, "name")
                            DungeonQol.showHistory(name, auto = false)
                            if (LookServer.available) PlayerInfo.show(name, null, auto = false)
                            1
                        }))
                .then(literal("run").executes { dev.triplea.addons.dungeon.DungeonRun.debugReport().forEach { Chat.info(it) }; 1 })
                .then(literal("recap").executes { dev.triplea.addons.feature.RunRecap.openLast(); 1 }
                    .then(literal("chat").executes { dev.triplea.addons.feature.RunRecap.printLast(); 1 })
                    .then(literal("party").executes { dev.triplea.addons.feature.RunRecap.toParty(); 1 }))
                .then(literal("p3").executes { P3Stats.printSummary(manual = true); 1 })
                .then(literal("i4").executes { I4Alert.test(); 1 }
                    .then(literal("debug").executes { dev.triplea.addons.feature.I4Helper.debug().forEach { Chat.info(it) }; 1 }))
                .then(literal("ss").executes { dev.triplea.addons.feature.SimonSaysSolver.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("beamdebug").executes {
                    MageBeam.debug = !MageBeam.debug
                    Chat.info("Beam debug " + (if (MageBeam.debug) "§aon§7: use your beam and the particles near you show here" else "§coff"))
                    1
                })
                .then(literal("dragondebug").executes {
                    DragonSpawnTimer.debug = !DragonSpawnTimer.debug
                    Chat.info("Dragon debug " + (if (DragonSpawnTimer.debug) "§aon" else "§coff"))
                    DragonSpawnTimer.status().forEach { Chat.info(it) }
                    1
                })
                .then(
                    literal("spraylead").executes { showSprayLead() }
                        .then(literal("ping").executes { setSprayLead(null) })
                        .then(
                            RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                "ms", IntegerArgumentType.integer(0, 2000),
                            ).executes { setSprayLead(IntegerArgumentType.getInteger(it, "ms")) },
                        ),
                )
                .then(literal("terminals").executes { openTerminalsNextTick = true; 1 })
                .then(literal("hud").executes { openHudEditorNextTick = true; 1 })
                .then(
                    literal("masks")
                        .then(literal("test").executes { MaskTimers.test(); Chat.line("§7Mask timers started (test)."); 1 })
                        .then(literal("reset").executes { MaskTimers.reset(); Chat.line("§7Mask timers reset."); 1 }),
                )
                .then(literal("fu").executes { PartyDisband.start(); 1 })
                .then(
                    literal("sky")
                        .executes { toggleSky() }
                        .then(
                            literal("time").then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                    "ticks", IntegerArgumentType.integer(0, 23999),
                                ).executes { setSkyTime(IntegerArgumentType.getInteger(it, "ticks")) },
                            ),
                        )
                        .then(literal("night").executes { setSkyTime(13000) })
                        .then(literal("midnight").executes { setSkyTime(18000) })
                        .then(literal("day").executes { setSkyTime(6000) })
                        .then(
                            literal("scope")
                                .then(literal("all").executes { setSkyScope(0, "everywhere") })
                                .then(literal("dungeon").executes { setSkyScope(1, "any dungeon") })
                                .then(literal("boss").executes { setSkyScope(2, "the F7/M7 boss room") }),
                        ),
                )
                .then(
                    literal("astral")
                        .executes { toggleAstral() }
                        .then(
                            literal("palette")
                                .then(literal("teal").executes { setAstralPalette(0) })
                                .then(literal("blue").executes { setAstralPalette(1) })
                                .then(literal("purple").executes { setAstralPalette(2) })
                                .then(literal("aurora").executes { setAstralPalette(3) })
                                .then(literal("storm").executes { setAstralPalette(4) })
                                .then(literal("galaxy").executes { setAstralPalette(5) })
                                .then(literal("nebula").executes { setAstralPalette(6) }),
                        )
                        .then(
                            literal("nebula").then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                    "percent", IntegerArgumentType.integer(0, 100),
                                ).executes { setAstralNebula(IntegerArgumentType.getInteger(it, "percent")) },
                            ),
                        )
                        .then(
                            literal("stars").then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                    "percent", IntegerArgumentType.integer(0, 100),
                                ).executes { setAstralStars(IntegerArgumentType.getInteger(it, "percent")) },
                            ),
                        )
                        .then(
                            literal("boss")
                                .then(literal("off").executes { setAstralBoss(0, "never in the boss") })
                                .then(literal("p2").executes { setAstralBoss(1, "only in F7/M7 phase 2 (Storm)") })
                                .then(literal("all").executes { setAstralBoss(2, "in the whole boss") }),
                        )
                        .then(literal("twinkle").executes { toggleAstralTwinkle() })
                        .then(
                            literal("plane")
                                .executes { setAstralPlaneOffset(null) }
                                .then(literal("reset").executes { setAstralPlaneOffset(0) })
                                .then(
                                    RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                        "blocks", IntegerArgumentType.integer(-40, 40),
                                    ).executes { setAstralPlaneOffset(IntegerArgumentType.getInteger(it, "blocks")) },
                                ),
                        )
                        .then(literal("planet").executes { toggleAstralPlanet() })
                        .then(
                            literal("image")
                                .executes { listAstralImages() }
                                .then(literal("off").executes { setAstralImage("") })
                                .then(
                                    RequiredArgumentBuilder.argument<FabricClientCommandSource, String>("file", StringArgumentType.greedyString())
                                        .suggests { _, b -> SkyImages.list().forEach { b.suggest(it) }; b.buildFuture() }
                                        .executes { setAstralImage(StringArgumentType.getString(it, "file")) },
                                ),
                        )
                        .then(literal("folder").executes { openSkyFolder() })
                        .then(
                            literal("rotate").then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                    "degrees", IntegerArgumentType.integer(0, 359),
                                ).executes { setAstralRotate(IntegerArgumentType.getInteger(it, "degrees")) },
                            ),
                        )
                        .then(literal("relock").executes { astralRelock() })
                        .then(literal("debug").executes { astralDebug() }),
                )
                .then(
                    literal("profit")
                        .executes { openProfitNextTick = true; 1 }
                        .then(literal("new").executes { dev.triplea.addons.feature.ProfitTracker.newSession(); Chat.success("New profit session started."); 1 })
                        .then(literal("debug").executes { dev.triplea.addons.feature.ProfitTracker.debug().forEach { Chat.info(it) }; 1 }),
                )
                .then(literal("drops").then(literal("test").executes { dev.triplea.addons.feature.ChestDrops.test(); 1 }))
                .then(literal("score").executes { dev.triplea.addons.feature.DungeonScore.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("livid").executes { dev.triplea.addons.feature.LividSolver.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("thorn").executes { dev.triplea.addons.feature.ThornHelper.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("ticks").executes { dev.triplea.addons.feature.BossTimers.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("relic").executes { dev.triplea.addons.feature.KingRelic.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("gate").executes { dev.triplea.addons.feature.GateMarker.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("terracotta").executes { dev.triplea.addons.feature.TerracottaTimer.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("puzzles").executes { dev.triplea.addons.feature.puzzle.PuzzleSolvers.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("etherwarp").executes { dev.triplea.addons.feature.EtherwarpGuide.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("gyro").executes { dev.triplea.addons.feature.GyroArea.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("spring").executes { dev.triplea.addons.feature.SpringBoots.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("rag").executes { dev.triplea.addons.feature.Ragnarock.debug().forEach { Chat.info(it) }; 1 })
                .then(literal("map").executes { dev.triplea.addons.dungeon.map.DungeonMap.debug().forEach { Chat.info(it) }; 1 })
                .then(
                    literal("starred")
                        .executes { toggleStarred() }
                        .then(literal("debug").executes { StarMobs.debugReport().forEach { Chat.info(it) }; 1 }),
                )
                .then(
                    literal("bats")
                        .executes { toggleBats() }
                        .apply { if (Edition.cheater) then(literal("visible").executes { toggleBatsVisible() }) }
                        .then(literal("line").executes { toggleBatLine() })
                        .then(literal("highlight").executes { toggleBatHighlight() })
                        .then(
                            literal("color").then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                                    "hex", StringArgumentType.word(),
                                ).executes { setBatColor(StringArgumentType.getString(it, "hex")) },
                            ),
                        )
                        .then(literal("debug").executes { debugBats() })
                        .then(
                            literal("range").then(
                                RequiredArgumentBuilder.argument<FabricClientCommandSource, Int>(
                                    "blocks", IntegerArgumentType.integer(5, 100),
                                ).executes { setBatRange(IntegerArgumentType.getInteger(it, "blocks")) },
                            ),
                        ),
                )

            dispatcher.register(root)
        }
    }

    private fun literal(name: String) = LiteralArgumentBuilder.literal<FabricClientCommandSource>(name)

    /** Optional floor argument ("M7", "f3", "E") with suggestions. */
    private fun floorArg() =
        RequiredArgumentBuilder.argument<FabricClientCommandSource, String>("floor", StringArgumentType.word())
            .suggests { _, builder ->
                (listOf("E") + (1..7).map { "F$it" } + (1..7).map { "M$it" }).forEach { builder.suggest(it) }
                builder.buildFuture()
            }

    /** `/ta <name>` toggles the feature, `/ta <name> message [text|reset]` shows / changes its message. */
    private fun messageFeature(
        name: String,
        toggle: () -> Int,
        show: () -> Int,
        set: (String) -> Int,
        reset: () -> Int,
    ): LiteralArgumentBuilder<FabricClientCommandSource> =
        literal(name)
            .executes { toggle() }
            .then(
                literal("message")
                    .executes { show() }
                    .then(literal("reset").executes { reset() })
                    .then(
                        RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
                            "text", StringArgumentType.greedyString(),
                        ).executes { set(StringArgumentType.getString(it, "text")) },
                    ),
            )

    private fun name() = RequiredArgumentBuilder.argument<FabricClientCommandSource, String>(
        "name", StringArgumentType.word(),
    )

    private fun openGui(): Int {
        openGuiNextTick = true
        return 1
    }

    private fun add(ctx: Ctx, reason: String): Int {
        val name = StringArgumentType.getString(ctx, "name")
        when (AddonsConfig.add(name, reason)) {
            AddResult.ADDED -> Chat.success("§f$name§a added to the blacklist.")
            AddResult.ALREADY_THERE -> Chat.error("§f$name§c is already on the list.")
            AddResult.INVALID_NAME -> Chat.error("Invalid name (1-16 characters: letters, numbers or _).")
        }
        return 1
    }

    private fun remove(ctx: Ctx): Int {
        val name = StringArgumentType.getString(ctx, "name")
        if (AddonsConfig.remove(name)) Chat.success("§f$name§a removed from the blacklist.")
        else Chat.error("§f$name§c was not on the list.")
        return 1
    }

    private fun list(): Int {
        val entries = AddonsConfig.data.blacklist
        if (entries.isEmpty()) {
            Chat.info("The blacklist is empty.")
            return 1
        }
        Chat.info("Blacklist §8(§f${entries.size}§8)§7:")
        entries.forEach {
            val reason = if (it.reason.isBlank()) "" else " §8- §7${it.reason}"
            Chat.raw(" §8• §f${it.name}$reason")
        }
        return 1
    }

    private fun copyBlacklist(): Int {
        val entries = AddonsConfig.data.blacklist
        if (entries.isEmpty()) {
            Chat.error("The blacklist is empty.")
            return 1
        }
        Minecraft.getInstance().keyboardHandler.clipboard = BlacklistText.write(entries)
        Chat.success("Blacklist copied (§f${entries.size}§a). Paste it to somebody: they add it with §f/ta blacklist import")
        return 1
    }

    private fun showMessage(): Int {
        Chat.info("Kick message: §f${AddonsConfig.data.kickMessage}")
        Chat.info("Use §f{name}§7 for the player and §f{reason}§7 for the reason. Change it with §f/ta message <text>")
        return 1
    }

    private fun setMessage(text: String): Int {
        AddonsConfig.setKickMessage(text)
        Chat.success("Message saved: §f${AddonsConfig.data.kickMessage}")
        if (!AddonsConfig.data.announceInParty) Chat.info("Note: \"Announce in party chat\" is off, enable it in /ta.")
        return 1
    }

    private fun resetMessage(): Int {
        AddonsConfig.setKickMessage(AddonsConfig.DEFAULT_MESSAGE)
        Chat.success("Message reset to default.")
        return 1
    }

    /** Every face, to click: it goes to the chat box. */
    private fun listFaces(): Int {
        val list = Component.literal("§7Chat faces, click one to write it")
        dev.triplea.addons.feature.ChatFaces.active().entries.chunked(3).forEach { row ->
            list.append("\n")
            row.forEach { (shortcut, text) ->
                list.append(Component.literal("  §7$shortcut §f$text").withStyle {
                    it.withClickEvent(ClickEvent.SuggestCommand(text)).withHoverEvent(HoverEvent.ShowText(Component.literal("§7Write §f$text")))
                })
            }
        }
        if (!AddonsConfig.data.chatFaces) list.append("\n§7They are off: turn them on in §f/ta§7, Party > Chat faces")
        Minecraft.getInstance().player?.sendSystemMessage(list)
        return 1
    }

    private fun toggleGreeter(): Int {
        val data = AddonsConfig.data
        data.greeterEnabled = !data.greeterEnabled
        AddonsConfig.save()
        if (data.greeterEnabled) Chat.success("Greeter §aenabled§a (Party Finder joins only).") else Chat.info("Greeter §cdisabled§7.")
        return 1
    }

    private fun showGreeterMessage(): Int {
        Chat.info("Greeter message: §f${AddonsConfig.data.greeterMessage}")
        Chat.info("Use §f{name}§7, §f{class}§7 and §f{level}§7. Change it with §f/ta greeter message <text>")
        return 1
    }

    private fun setGreeterMessage(text: String): Int {
        AddonsConfig.setGreeterMessage(text)
        Chat.success("Greeter message saved: §f${AddonsConfig.data.greeterMessage}")
        if (!AddonsConfig.data.greeterEnabled) Chat.info("Note: the greeter is off, enable it with /ta greeter.")
        return 1
    }

    private fun resetGreeterMessage(): Int {
        AddonsConfig.setGreeterMessage(AddonsConfig.DEFAULT_GREETER)
        Chat.success("Greeter message reset to default.")
        return 1
    }

    private fun toggleFarewell(): Int {
        val data = AddonsConfig.data
        data.farewellEnabled = !data.farewellEnabled
        AddonsConfig.save()
        if (data.farewellEnabled) Chat.success("Farewell §aenabled§a (sent when a dungeon run ends).") else Chat.info("Farewell §cdisabled§7.")
        return 1
    }

    private fun showFarewellMessage(): Int {
        Chat.info("Farewell message: §f${AddonsConfig.data.farewellMessage}")
        Chat.info("Change it with §f/ta farewell message <text>")
        return 1
    }

    private fun setFarewellMessage(text: String): Int {
        AddonsConfig.setFarewellMessage(text)
        Chat.success("Farewell message saved: §f${AddonsConfig.data.farewellMessage}")
        if (!AddonsConfig.data.farewellEnabled) Chat.info("Note: the farewell is off, enable it with /ta farewell.")
        return 1
    }

    private fun resetFarewellMessage(): Int {
        AddonsConfig.setFarewellMessage(AddonsConfig.DEFAULT_FAREWELL)
        Chat.success("Farewell message reset to default.")
        return 1
    }

    private fun toggleSky(): Int {
        val data = AddonsConfig.data
        data.skyEnabled = !data.skyEnabled
        AddonsConfig.save()
        if (data.skyEnabled) Chat.success("Sky change §aenabled§a (time ${data.skyTime}).") else Chat.info("Sky change §cdisabled§7.")
        return 1
    }

    private fun setSkyTime(ticks: Int): Int {
        AddonsConfig.data.skyTime = ticks
        AddonsConfig.data.skyEnabled = true
        AddonsConfig.save()
        Chat.success("Sky time set to §f$ticks§a (0 = sunrise, 6000 = noon, 13000 = night, 18000 = midnight).")
        return 1
    }

    private fun toggleAstral(): Int {
        val data = AddonsConfig.data
        data.astralEnabled = !data.astralEnabled
        AddonsConfig.save()
        if (data.astralEnabled) {
            Chat.success("Astral sky §aenabled§a. It shows wherever the real sky is visible.")
        } else Chat.info("Astral sky §cdisabled§7.")
        return 1
    }

    private fun setAstralPalette(index: Int): Int {
        AddonsConfig.data.astralPalette = index
        AddonsConfig.data.astralEnabled = true
        AddonsConfig.save()
        Chat.success("Astral sky palette: §f${AstralSky.paletteName(index)}")
        return 1
    }

    private fun setAstralNebula(percent: Int): Int {
        AddonsConfig.data.astralNebula = percent
        AddonsConfig.save()
        Chat.success("Astral sky nebula: §f$percent%")
        return 1
    }

    /** null = only show the current value. */
    private fun setAstralPlaneOffset(blocks: Int?): Int {
        if (blocks != null) {
            AddonsConfig.data.astralPlaneOffset = blocks
            AddonsConfig.save()
        }
        Chat.success("Astral sky indoor plane offset: §f${AddonsConfig.data.astralPlaneOffset}§a blocks (negative = lower, hides more of the roof)")
        return 1
    }

    private fun setAstralStars(percent: Int): Int {
        AddonsConfig.data.astralStars = percent
        AddonsConfig.save()
        Chat.success("Astral sky stars: §f$percent%")
        return 1
    }

    private fun toggleAstralTwinkle(): Int {
        val data = AddonsConfig.data
        data.astralTwinkle = !data.astralTwinkle
        AddonsConfig.save()
        Chat.success("Star twinkle ${if (data.astralTwinkle) "§aon" else "§coff"}§7.")
        return 1
    }

    private fun toggleAstralPlanet(): Int {
        val data = AddonsConfig.data
        data.astralPlanet = !data.astralPlanet
        AddonsConfig.save()
        Chat.success("Astral sky planet ${if (data.astralPlanet) "§aon" else "§coff"}§7.")
        return 1
    }

    private fun listAstralImages(): Int {
        val files = SkyImages.list()
        val current = AddonsConfig.data.astralImage
        Chat.info("Sky pictures in §f${SkyImages.folder.toAbsolutePath()}§7:")
        if (files.isEmpty()) Chat.info("§8(none yet: put PNG/JPG files there, or use §7/ta astral folder§8)")
        files.forEach { Chat.info("${if (it == current) "§a▶ " else "§7- "}§f$it") }
        Chat.info("Now: §f${if (current.isBlank()) "procedural" else current}§7. Use §f/ta astral image <file>§7 or §f/ta astral image off§7.")
        return 1
    }

    private fun setAstralImage(name: String): Int {
        val data = AddonsConfig.data
        if (name.isBlank()) {
            data.astralImage = ""
            AddonsConfig.save()
            Chat.success("Astral sky: procedural sky.")
            return 1
        }
        if (SkyImages.file(name) == null) {
            Chat.error("No picture called §f$name§c in the sky folder (/ta astral image to list them).")
            return 0
        }
        data.astralImage = name
        data.astralEnabled = true
        AddonsConfig.save()
        Chat.success("Astral sky picture: §f$name")
        return 1
    }

    private fun openSkyFolder(): Int {
        if (SkyImages.openFolder()) Chat.success("Opened the sky pictures folder.")
        else Chat.info("Sky pictures folder: §f${SkyImages.folder.toAbsolutePath()}")
        return 1
    }

    private fun setAstralRotate(deg: Int): Int {
        AddonsConfig.data.astralImageRotate = deg
        AddonsConfig.save()
        Chat.success("Astral sky picture rotated §f$deg°")
        return 1
    }

    private fun astralRelock(): Int {
        AstralSky.forgetLocks()
        Chat.success("Astral sky heights forgotten: they will be measured again (and then stay fixed).")
        return 1
    }

    private fun astralDebug(): Int {
        AstralSky.debugReport().forEach { Chat.info(it) }
        return 1
    }

    private fun setAstralBoss(mode: Int, label: String): Int {
        AddonsConfig.data.astralBoss = mode
        AddonsConfig.save()
        Chat.success("Astral sky in the boss: §f$label§a.")
        return 1
    }

    private fun setSkyScope(scope: Int, label: String): Int {
        AddonsConfig.data.skyScope = scope
        AddonsConfig.save()
        Chat.success("The sky change now applies in §f$label§a.")
        return 1
    }

    private fun toggleDiorite(): Int {
        val data = AddonsConfig.data
        data.iHateDiorite = !data.iHateDiorite
        AddonsConfig.save()
        if (data.iHateDiorite) Chat.success("I hate diorite §aenabled§a.") else Chat.info("I hate diorite §cdisabled§7.")
        return 1
    }

    private fun toggleStarred(): Int {
        val data = AddonsConfig.data
        data.starMobs = !data.starMobs
        AddonsConfig.save()
        if (data.starMobs) Chat.success("Starred mobs §aenabled§a.") else Chat.info("Starred mobs §cdisabled§7.")
        return 1
    }

    private fun toggleBats(): Int {
        val data = AddonsConfig.data
        data.batTracer = !data.batTracer
        AddonsConfig.save()
        if (data.batTracer) Chat.success("Bat tracer §aenabled§a.") else Chat.info("Bat tracer §cdisabled§7.")
        return 1
    }

    private fun toggleBatsVisible(): Int {
        val data = AddonsConfig.data
        data.batTracerNeedsLineOfSight = !data.batTracerNeedsLineOfSight
        AddonsConfig.save()
        if (data.batTracerNeedsLineOfSight) Chat.success("Bat tracer: §aonly bats in line of sight§a.") else Chat.info("Bat tracer: §ealso bats behind walls§7.")
        return 1
    }

    private fun toggleBatLine(): Int {
        val data = AddonsConfig.data
        data.batTracerLine = !data.batTracerLine
        AddonsConfig.save()
        if (data.batTracerLine) Chat.success("Bat line §aenabled§a.") else Chat.info("Bat line §cdisabled§7.")
        return 1
    }

    private fun toggleBatHighlight(): Int {
        val data = AddonsConfig.data
        data.batHighlight = !data.batHighlight
        AddonsConfig.save()
        if (data.batHighlight) Chat.success("Bat highlight §aenabled§a.") else Chat.info("Bat highlight §cdisabled§7.")
        return 1
    }

    private fun setBatColor(hex: String): Int {
        val color = AddonsConfig.parseHex(hex)
        if (color == null) {
            Chat.info("§cInvalid color. Use 6 hex digits, e.g. §f/ta bats color 55FF55")
            return 0
        }
        AddonsConfig.data.batColor = color
        AddonsConfig.save()
        Chat.success("Bat color set to §f#${AddonsConfig.hex(color)}§a.")
        return 1
    }

    private fun toggleSplitsCompare(): Int {
        val d = AddonsConfig.data
        d.splitsCompare = if (d.splitsCompare == 1) 0 else 1
        AddonsConfig.save()
        Chat.success("Splits now compare against " + (if (d.splitsCompare == 1) "§fyour best segments" else "§fyour PB run") + "§a.")
        return 1
    }

    private fun toggleSplitsChat(): Int {
        val d = AddonsConfig.data
        d.splitsChat = !d.splitsChat
        AddonsConfig.save()
        Chat.success("Split lines in chat " + (if (d.splitsChat) "§aon" else "§coff") + "§a.")
        return 1
    }

    private fun debugLocation(): Int {
        dev.triplea.addons.util.DungeonState.debugReport().forEach { Chat.info(it) }
        return 1
    }

    private fun debugBats(): Int {
        dev.triplea.addons.feature.BatTracer.debugReport().forEach { Chat.info(it) }
        return 1
    }

    private fun setBatRange(blocks: Int): Int {
        AddonsConfig.data.batTracerRange = blocks
        AddonsConfig.save()
        Chat.success("Bat tracer range set to §f$blocks§a blocks.")
        return 1
    }

    private fun setRequeueDelay(seconds: Int): Int {
        AddonsConfig.data.requeueDelay = seconds
        AddonsConfig.save()
        Chat.success("The auto requeue now waits §f$seconds s§a." + if (AddonsConfig.data.autoRequeue) "" else " §7It is off, turn it on in /ta.")
        return 1
    }

    private fun toggle(): Int {
        val data = AddonsConfig.data
        data.enabled = !data.enabled
        AddonsConfig.save()
        if (data.enabled) Chat.success("Auto-kick §aenabled§a.") else Chat.info("Auto-kick §cdisabled§7.")
        return 1
    }

    private fun showSprayLead(): Int {
        val d = AddonsConfig.data
        val ping = DragonSpawnTimer.currentPing()
        val mode = if (d.sprayLeadUsePing) "your ping" else "${d.sprayLeadTimeMs} ms"
        Chat.info("The spray message shows §f${DragonSpawnTimer.leadMs()} ms §7before the dragon spawns (§f$mode§7). Your ping now: §f${if (ping > 0) "$ping ms" else "?"}")
        Chat.info("Change it: §f/ta spraylead <ms> §7or §f/ta spraylead ping")
        return 1
    }

    private fun setSprayLead(ms: Int?): Int {
        val d = AddonsConfig.data
        if (ms == null) d.sprayLeadUsePing = true else { d.sprayLeadUsePing = false; d.sprayLeadTimeMs = ms }
        AddonsConfig.save()
        Chat.success(if (ms == null) "The spray message now uses your ping as the lead." else "The spray message now shows §f$ms ms §abefore the spawn.")
        return 1
    }

    // ───────────────────────── What the others see of each player: only for the author ─────────────────────────

    private val GIVES = mapOf("image" to "one image cape", "gif" to "one GIF cape", "size" to "their size")
    private val TAKES = GIVES + ("capes" to "their approved capes")

    private fun accessCommands(): LiteralArgumentBuilder<FabricClientCommandSource> {
        fun change(give: Boolean) = literal(if (give) "give" else "take").then(
            name().also { player ->
                for (what in (if (give) GIVES else TAKES).keys) player.then(literal(what).executes { changeAccess(StringArgumentType.getString(it, "name"), what, give) })
            },
        )
        return literal("access").requires { SharedLooks.isMaker }.executes { listAccess() }
            .then(change(true)).then(change(false))
            .then(literal("code").executes {
                access({ LookServer.adminCode(it) }) { Chat.info("Open §f${LookServer.adminPage}§7 and write §f$it§7. It works once, for 10 minutes.") }
            })
            .then(literal("logout").executes { access({ LookServer.closeAdmin(it) }) { Chat.success("Closed in every phone and computer.") } })
    }

    private fun <T> access(ask: (LookServer.Identity) -> T, done: (T) -> Unit): Int {
        SharedLooks.signed(ask) { result ->
            result.onSuccess(done).onFailure {
                Chat.error(when ((it as? LookServer.Refused)?.reason) {
                    "no account" -> "There is no account with that name."
                    "not found" -> "The server is not updated."
                    else -> "It didn't work, nothing was changed. Try again."
                })
            }
        }
        return 1
    }

    private fun changeAccess(name: String, what: String, give: Boolean) =
        access({ LookServer.changeAccess(it, give, LookServer.accountOf(name), name, what) }) {
            Chat.success(if (give) "$name has ${GIVES[what]} now." else "You took ${TAKES[what]} from $name.")
        }

    private fun listAccess() = access({ LookServer.holders(it) }) { list ->
        if (list.isEmpty()) Chat.info("Nobody has access yet. Give it with §f/ta access give <name>§7.")
        for (h in list) Chat.info("§f${h.name}§7: " + listOfNotNull(
            "size".takeIf { h.size }, "${h.images} image to send".takeIf { h.images > 0 }, "${h.gifs} GIF to send".takeIf { h.gifs > 0 }, "${h.used} approved".takeIf { h.used > 0 },
        ).joinToString(", "))
    }
}
