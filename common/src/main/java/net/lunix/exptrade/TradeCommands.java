package net.lunix.exptrade;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import static net.lunix.exptrade.TradeManager.*;

public class TradeCommands {

    /** What a give, request or admin transfer does once its amount is parsed. */
    @FunctionalInterface
    private interface TradeAction {
        void run(CommandContext<CommandSourceStack> ctx, int amount, boolean isExp, boolean all) throws CommandSyntaxException;
    }

    /** "levels <n>|all" and "exp <n>|all", shared by give, request and admin transfer. */
    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T amounts(T node, TradeAction action) {
        for (boolean isExp : new boolean[] {false, true}) {
            node.then(Commands.literal(isExp ? "exp" : "levels")
                    .then(Commands.argument("amount", IntegerArgument.integer(1))
                            .executes(ctx -> { action.run(ctx, IntegerArgument.getInteger(ctx, "amount"), isExp, false); return 1; }))
                    .then(Commands.literal("all")
                            .executes(ctx -> { action.run(ctx, 0, isExp, true); return 1; })));
        }
        return node;
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("exptrade")

                .then(Commands.literal("help").executes(ctx -> showHelp(ctx.getSource())))

                // /exptrade give <player> levels|exp <number>|all
                .then(Commands.literal("give")
                        .then(amounts(Commands.argument("player", EntityArgument.player()), (ctx, amount, isExp, all) ->
                                TradeManager.offer(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx, "player"),
                                        amount, isExp, all, ctx.getSource().getServer()))))

                // /exptrade request <player> levels|exp <number>|all
                .then(Commands.literal("request")
                        .then(amounts(Commands.argument("player", EntityArgument.player()), (ctx, amount, isExp, all) ->
                                TradeManager.request(ctx.getSource().getPlayerOrException(), EntityArgument.getPlayer(ctx, "player"),
                                        amount, isExp, all, ctx.getSource().getServer()))))

                // /exptrade accept [<player>]
                .then(Commands.literal("accept")
                        .executes(ctx -> {
                            TradeManager.accept(ctx.getSource().getPlayerOrException(), null, ctx.getSource().getServer());
                            return 1;
                        })
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    TradeManager.accept(ctx.getSource().getPlayerOrException(),
                                            EntityArgument.getPlayer(ctx, "player").getUUID(), ctx.getSource().getServer());
                                    return 1;
                                })))

                // /exptrade decline [<player>]
                .then(Commands.literal("decline")
                        .executes(ctx -> {
                            TradeManager.decline(ctx.getSource().getPlayerOrException(), null, ctx.getSource().getServer());
                            return 1;
                        })
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    TradeManager.decline(ctx.getSource().getPlayerOrException(),
                                            EntityArgument.getPlayer(ctx, "player").getUUID(), ctx.getSource().getServer());
                                    return 1;
                                })))

                // /exptrade cancel [<player>]; "cancel id <n>" is what the [Cancel] button runs
                .then(Commands.literal("cancel")
                        .executes(ctx -> {
                            TradeManager.cancel(ctx.getSource().getPlayerOrException(), null, ctx.getSource().getServer());
                            return 1;
                        })
                        .then(Commands.literal("id")
                                .then(Commands.argument("id", IntegerArgument.integer(1))
                                        .executes(ctx -> {
                                            TradeManager.cancelById(ctx.getSource().getPlayerOrException(),
                                                    IntegerArgument.getInteger(ctx, "id"), ctx.getSource().getServer());
                                            return 1;
                                        })))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    TradeManager.cancel(ctx.getSource().getPlayerOrException(),
                                            EntityArgument.getPlayer(ctx, "player").getUUID(), ctx.getSource().getServer());
                                    return 1;
                                })))

                // /exptrade pending
                .then(Commands.literal("pending")
                        .executes(ctx -> {
                            TradeManager.openQueueGui(ctx.getSource().getPlayerOrException(), ctx.getSource().getServer(), 0);
                            return 1;
                        }))

                // /exptrade threshold [<levels>]
                .then(Commands.literal("threshold")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            player.sendSystemMessage(msg(ChatFormatting.GREEN, "Your XP trade threshold is ",
                                    hl(PlayerDataStore.getThreshold(player.getUUID())), " levels."));
                            return 1;
                        })
                        .then(Commands.argument("levels", IntegerArgument.integer(0))
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    int threshold = IntegerArgument.getInteger(ctx, "levels");
                                    PlayerDataStore.setThreshold(player.getUUID(), threshold);
                                    player.sendSystemMessage(msg(ChatFormatting.GREEN, "Your XP trade threshold set to ",
                                            hl(threshold), " levels."));
                                    return 1;
                                })))

                // /exptrade admin ... (admin only)
                .then(Commands.literal("admin")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("transfer")
                                .then(Commands.argument("from", EntityArgument.player())
                                        .then(amounts(Commands.argument("to", EntityArgument.player()), (ctx, amount, isExp, all) ->
                                                TradeManager.adminTransfer(EntityArgument.getPlayer(ctx, "from"),
                                                        EntityArgument.getPlayer(ctx, "to"), amount, isExp, all, ctx.getSource())))))
                        .then(Commands.literal("confirm")
                                .executes(ctx -> {
                                    TradeManager.adminConfirm(ctx.getSource(), ctx.getSource().getServer());
                                    return 1;
                                }))
                        .then(Commands.literal("cancel")
                                .executes(ctx -> {
                                    TradeManager.adminCancel(ctx.getSource());
                                    return 1;
                                })))

                // /exptrade config ... (admin only)
                .then(Commands.literal("config")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("timeout")
                                .then(Commands.argument("seconds", IntegerArgument.integer(ModConfig.MIN_TIMEOUT, ModConfig.MAX_TIMEOUT))
                                        .executes(ctx -> {
                                            int seconds = IntegerArgument.getInteger(ctx, "seconds");
                                            ModConfig.get().timeoutSeconds = seconds;
                                            ModConfig.save();
                                            ctx.getSource().sendSuccess(() -> msg(ChatFormatting.GREEN, "Trade timeout set to ",
                                                    hl(seconds), " seconds."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("maxqueue")
                                .then(Commands.argument("size", IntegerArgument.integer(1, ModConfig.MAX_INCOMING))
                                        .executes(ctx -> {
                                            int size = IntegerArgument.getInteger(ctx, "size");
                                            ModConfig.get().maxQueueSize = size;
                                            ModConfig.save();
                                            ctx.getSource().sendSuccess(() -> msg(ChatFormatting.GREEN, "Max incoming trades set to ",
                                                    hl(size), "."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("maxoutgoing")
                                .then(Commands.argument("size", IntegerArgument.integer(1, ModConfig.MAX_OUTGOING))
                                        .executes(ctx -> {
                                            int size = IntegerArgument.getInteger(ctx, "size");
                                            ModConfig.get().maxOutgoing = size;
                                            ModConfig.save();
                                            ctx.getSource().sendSuccess(() -> msg(ChatFormatting.GREEN, "Max outgoing trades set to ",
                                                    hl(size), "."), true);
                                            return 1;
                                        })))
                        .then(Commands.literal("reload")
                                .executes(ctx -> {
                                    if (ModConfig.load()) {
                                        ctx.getSource().sendSuccess(() -> green("expTrade config reloaded."), true);
                                    } else {
                                        ctx.getSource().sendFailure(red("Could not read exptrade.json. It was kept as a .bad file and the settings were not changed. See the server log."));
                                    }
                                    return 1;
                                })))
        );
    }

    private static int showHelp(CommandSourceStack source) {
        source.sendSystemMessage(text("=== expTrade Help ===", ChatFormatting.GOLD));
        source.sendSystemMessage(helpLine("/exptrade give <player> levels|exp <number>|all", "Offer XP to a player"));
        source.sendSystemMessage(helpLine("/exptrade request <player> levels|exp <number>|all", "Ask a player for XP"));
        source.sendSystemMessage(helpLine("/exptrade accept|decline [player]", "Answer the first trade, or one from a player"));
        source.sendSystemMessage(helpLine("/exptrade pending", "Open your trade queue"));
        source.sendSystemMessage(helpLine("/exptrade cancel [player]", "Cancel your outgoing trades"));
        source.sendSystemMessage(helpLine("/exptrade threshold [levels]", "Show or set the level requests can't take you below"));
        source.sendSystemMessage(helpLine("/exptrade help", "Show this help message"));
        if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            source.sendSystemMessage(text("--- Admin ---", ChatFormatting.RED));
            source.sendSystemMessage(helpLine("/exptrade admin transfer <from> <to> levels|exp <number>|all", "Move XP between players (asks to confirm)"));
            source.sendSystemMessage(helpLine("/exptrade config timeout <10-300>", "Seconds before a trade expires"));
            source.sendSystemMessage(helpLine("/exptrade config maxqueue <1-" + ModConfig.MAX_INCOMING + ">", "Most incoming trades per player"));
            source.sendSystemMessage(helpLine("/exptrade config maxoutgoing <1-" + ModConfig.MAX_OUTGOING + ">", "Most outgoing trades per player"));
            source.sendSystemMessage(helpLine("/exptrade config reload", "Reload the config file"));
        }
        return 1;
    }

    private static net.minecraft.network.chat.MutableComponent helpLine(String command, String description) {
        return text(command, ChatFormatting.YELLOW).append(gray(" - " + description));
    }
}
