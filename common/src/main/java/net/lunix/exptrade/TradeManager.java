package net.lunix.exptrade;

import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

import java.util.*;
import java.util.function.Predicate;

public class TradeManager {

    /**
     * @param id           unique for this server session, so a click always finds the exact trade it showed
     * @param initiatorId  UUID of the player who created this trade
     * @param giverId      UUID of the player who will lose XP
     * @param receiverId   UUID of the player who will gain XP
     * @param responderId  UUID of the player who must accept or decline
     * @param amount       levels or raw XP to transfer (ignored when all=true)
     * @param isExp        if true, amount is raw XP; if false, amount is levels
     * @param all          if true, transfer all XP from giver
     * @param expiresAt    System.currentTimeMillis() expiry timestamp
     */
    private record PendingTrade(
            long id,
            UUID initiatorId,
            String initiatorName,
            UUID giverId,
            UUID receiverId,
            UUID responderId,
            long amount,
            boolean isExp,
            boolean all,
            long expiresAt
    ) {
        /** An offer is given by the player who sent it; a request is given by the player who answers it. */
        boolean isOffer() { return giverId.equals(initiatorId); }
    }

    private record PendingAdminTransfer(UUID fromId, UUID toId, long amount, boolean isExp, boolean all) {}

    // Per-player incoming trade queue, keyed by responderId
    private static final Map<UUID, List<PendingTrade>> pendingTrades = new HashMap<>();

    // Keyed by admin UUID: one pending confirmation per admin at a time
    private static final Map<UUID, PendingAdminTransfer> pendingAdminTransfers = new HashMap<>();

    private static long nextTradeId = 1;

    /** Pending trades only live as long as the server; singleplayer must not carry them into the next world. */
    public static void clear() {
        pendingTrades.clear();
        pendingAdminTransfers.clear();
    }

    /**
     * Cancels every trade the player sent or was sent, and any admin transfer they are part
     * of, telling everyone else involved. Called when a player dies or leaves, so nothing
     * stale is left in anyone's queue. why = "died" or "left the game".
     */
    public static void cancelAllFor(ServerPlayer player, MinecraftServer server, String why) {
        UUID id = player.getUUID();
        String name = player.getName().getString();
        boolean any = false;

        Iterator<Map.Entry<UUID, List<PendingTrade>>> mapIter = pendingTrades.entrySet().iterator();
        while (mapIter.hasNext()) {
            Map.Entry<UUID, List<PendingTrade>> entry = mapIter.next();
            Iterator<PendingTrade> queueIter = entry.getValue().iterator();
            while (queueIter.hasNext()) {
                PendingTrade trade = queueIter.next();
                UUID other = trade.initiatorId().equals(id) ? trade.responderId()
                        : trade.responderId().equals(id) ? trade.initiatorId() : null;
                if (other == null) continue;
                queueIter.remove();
                any = true;
                ServerPlayer otherPlayer = server.getPlayerList().getPlayer(other);
                if (otherPlayer != null)
                    otherPlayer.sendSystemMessage(msg(ChatFormatting.GRAY, hl(name), " " + why
                            + ", so their trade with you was cancelled."));
            }
            if (entry.getValue().isEmpty()) mapIter.remove();
        }

        pendingAdminTransfers.remove(id);
        Iterator<Map.Entry<UUID, PendingAdminTransfer>> adminIter = pendingAdminTransfers.entrySet().iterator();
        while (adminIter.hasNext()) {
            Map.Entry<UUID, PendingAdminTransfer> entry = adminIter.next();
            if (!entry.getValue().fromId().equals(id) && !entry.getValue().toId().equals(id)) continue;
            adminIter.remove();
            ServerPlayer admin = server.getPlayerList().getPlayer(entry.getKey());
            if (admin != null)
                admin.sendSystemMessage(msg(ChatFormatting.GRAY, hl(name), " " + why + ", so your admin transfer was cancelled."));
        }

        if (player.containerMenu instanceof TradeQueueMenu) player.closeContainer();
        if (any && why.equals("died"))
            player.sendSystemMessage(gray("Your pending XP trades were cancelled because you died."));
    }

    // -------------------------------------------------------------------------
    // XP math
    //
    // Everything is in long, and levels are found with a direct search rather
    // than a count, so absurd /xp values can't overflow or stall the server.
    // -------------------------------------------------------------------------

    /** Highest level the long math can represent (9 * level^2 must fit); anything above is treated as this. */
    private static final long MAX_LEVEL = 1_000_000_000L;

    private static long xpPerLevel(long level) {
        if (level <= 15) return 2 * level + 7;
        if (level <= 30) return 5 * level - 38;
        return 9 * level - 158;
    }

    /** Total XP needed to reach a level, using vanilla's exact integer formula. */
    private static long totalXpForLevel(long level) {
        level = Math.clamp(level, 0, MAX_LEVEL);
        if (level <= 16) return level * level + 6 * level;
        if (level <= 31) return (5 * level * level - 81 * level + 720) / 2;
        return (9 * level * level - 325 * level + 4440) / 2;
    }

    /** Highest level whose total XP is at most totalXp. */
    private static int levelForTotalXp(long totalXp) {
        long lo = 0, hi = MAX_LEVEL;
        while (lo < hi) {
            long mid = (lo + hi + 1) >>> 1;
            if (totalXpForLevel(mid) <= totalXp) lo = mid; else hi = mid - 1;
        }
        return (int) Math.min(lo, Integer.MAX_VALUE);
    }

    /** XP held by the top `levels` levels of a player at currentLevel. */
    public static long rawXpCost(int currentLevel, long levels) {
        return totalXpForLevel(currentLevel) - totalXpForLevel(Math.max(0, currentLevel - levels));
    }

    /**
     * Actual current XP derived from experienceLevel + experienceProgress.
     * player.totalExperience is cumulative and does not decrease when XP is spent
     * on enchanting/anvils (those use giveExperienceLevels which bypasses it).
     */
    private static long actualCurrentXp(ServerPlayer player) {
        int level = Math.max(player.experienceLevel, 0);
        return totalXpForLevel(level) + Math.round(player.experienceProgress * xpPerLevel(level));
    }

    /**
     * The giver's total after dropping exactly `levels` levels with the XP bar at the same
     * percentage, so giving 20 levels always costs 20 levels and every point removed is given.
     */
    private static long xpAfterLosingLevels(ServerPlayer giver, long levels) {
        long level = Math.max(0, giver.experienceLevel - levels);
        return totalXpForLevel(level) + Math.round(giver.experienceProgress * xpPerLevel(level));
    }

    /** Sets a player's XP to an exact total. setExperienceLevels/Points also sync it to the client. */
    private static void setCurrentXp(ServerPlayer player, long total) {
        total = Math.max(0, total);
        int level = levelForTotalXp(total);
        player.setExperienceLevels(level);
        player.setExperiencePoints((int) Math.min(Integer.MAX_VALUE, total - totalXpForLevel(level)));
    }

    // -------------------------------------------------------------------------
    // Queue helpers
    // -------------------------------------------------------------------------

    private static List<PendingTrade> outgoing(UUID initiatorId) {
        List<PendingTrade> result = new ArrayList<>();
        for (List<PendingTrade> queue : pendingTrades.values())
            for (PendingTrade trade : queue)
                if (trade.initiatorId().equals(initiatorId)) result.add(trade);
        return result;
    }

    private static int incomingCount(UUID responderId) {
        List<PendingTrade> queue = pendingTrades.get(responderId);
        return queue == null ? 0 : queue.size();
    }

    /** First trade in the responder's queue from a specific initiator, or null. */
    private static PendingTrade findTradeFrom(UUID responderId, UUID initiatorId) {
        List<PendingTrade> queue = pendingTrades.get(responderId);
        if (queue == null) return null;
        return queue.stream().filter(t -> t.initiatorId().equals(initiatorId)).findFirst().orElse(null);
    }

    private static PendingTrade findTradeById(UUID responderId, long id) {
        List<PendingTrade> queue = pendingTrades.get(responderId);
        if (queue == null) return null;
        return queue.stream().filter(t -> t.id() == id).findFirst().orElse(null);
    }

    /** Removes a trade from a responder's queue. Cleans up the map if the queue becomes empty. */
    private static void removeTrade(PendingTrade trade) {
        List<PendingTrade> queue = pendingTrades.get(trade.responderId());
        if (queue == null) return;
        queue.remove(trade);
        if (queue.isEmpty()) pendingTrades.remove(trade.responderId());
    }

    /** Cancels this player's outgoing trades that match, telling each responder. Returns how many. */
    private static int cancelOutgoing(ServerPlayer initiator, MinecraftServer server, Predicate<PendingTrade> which) {
        int count = 0;
        for (PendingTrade trade : outgoing(initiator.getUUID())) {
            if (!which.test(trade)) continue;
            removeTrade(trade);
            count++;
            ServerPlayer responder = server.getPlayerList().getPlayer(trade.responderId());
            if (responder != null)
                responder.sendSystemMessage(msg(ChatFormatting.GRAY, hl(initiator.getName().getString()),
                        " cancelled their trade with you."));
        }
        return count;
    }

    /** Notifies a player if they still have queued trades after a transaction. */
    private static void notifyQueueRemaining(ServerPlayer responder) {
        int left = incomingCount(responder.getUUID());
        if (left > 0) {
            responder.sendSystemMessage(msg(ChatFormatting.GRAY, "You have ", hl(left), " more pending trade(s). ")
                    .append(viewQueueButton()));
        }
    }

    // -------------------------------------------------------------------------
    // Amounts and checks
    // -------------------------------------------------------------------------

    /**
     * XP a trade would move from the giver right now. Requests are limited to what the
     * giver holds above their threshold; offers and admin transfers are not.
     */
    private static long xpToMove(ServerPlayer giver, long amount, boolean isExp, boolean all, boolean limitByThreshold) {
        long current = actualCurrentXp(giver);
        long xp = all ? current : isExp ? amount : current - xpAfterLosingLevels(giver, amount);
        if (limitByThreshold) {
            long reserved = totalXpForLevel(PlayerDataStore.getThreshold(giver.getUUID()));
            xp = Math.min(xp, Math.max(0, current - reserved));
        }
        return Math.min(xp, current);
    }

    /** Whether the giver holds the full fixed amount (always true for "all" if they have any XP). */
    private static boolean hasEnough(ServerPlayer giver, long amount, boolean isExp, boolean all) {
        if (all) return actualCurrentXp(giver) > 0;
        return isExp ? actualCurrentXp(giver) >= amount : giver.experienceLevel >= amount;
    }

    /** Dead players can't trade: XP left on the death screen is about to be lost, not traded. */
    private static boolean bothAlive(ServerPlayer a, ServerPlayer b) {
        return a.isAlive() && b.isAlive();
    }

    // -------------------------------------------------------------------------
    // Trade execution
    // -------------------------------------------------------------------------

    /** Moves exactly xp from giver to receiver and tells both. limited = cut down by the giver's threshold. */
    private static void moveXp(ServerPlayer giver, ServerPlayer receiver, long xp, boolean limited) {
        int giverLevelsBefore = giver.experienceLevel;
        setCurrentXp(giver, actualCurrentXp(giver) - xp);
        setCurrentXp(receiver, actualCurrentXp(receiver) + xp);
        // Gained XP counts toward the death-screen score, as vanilla pickups do; spent XP never lowers it
        receiver.totalExperience = (int) Math.min(Integer.MAX_VALUE, receiver.totalExperience + xp);
        int levels = giverLevelsBefore - giver.experienceLevel;

        MutableComponent gave = msg(ChatFormatting.GREEN, "You gave ", hl(xp), " raw XP (", hl(levels),
                " level(s)) to ", hl(receiver.getName().getString()), ".");
        MutableComponent got = msg(ChatFormatting.GREEN, "You received ", hl(xp), " raw XP from ",
                hl(giver.getName().getString()), ".");
        if (limited) {
            gave.append(gray(" Limited by your threshold of " + PlayerDataStore.getThreshold(giver.getUUID()) + " levels."));
            got.append(gray(" Limited by their threshold."));
        }
        giver.sendSystemMessage(gave);
        receiver.sendSystemMessage(got);
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    public static void offer(ServerPlayer giver, ServerPlayer receiver,
                             int amount, boolean isExp, boolean all, MinecraftServer server) {
        if (giver.getUUID().equals(receiver.getUUID())) {
            giver.sendSystemMessage(red("You cannot trade with yourself."));
            return;
        }
        if (!bothAlive(giver, receiver)) {
            giver.sendSystemMessage(red("Trades need both players to be alive."));
            return;
        }
        if (!hasEnough(giver, amount, isExp, all)) {
            giver.sendSystemMessage(all ? red("You have no XP to give.")
                    : isExp ? msg(ChatFormatting.RED, "You only have ", hl(actualCurrentXp(giver)), " raw XP (need ", hl(amount), ").")
                    : msg(ChatFormatting.RED, "You only have ", hl(giver.experienceLevel), " levels (need ", hl(amount), ")."));
            return;
        }
        if (!roomFor(giver, receiver)) return;

        PendingTrade trade = queue(giver, giver.getUUID(), receiver.getUUID(), receiver.getUUID(), amount, isExp, all);

        String desc = tradeDesc(trade.amount(), isExp, all);
        MutableComponent balance = balanceInfo(giver, receiver, xpToMove(giver, amount, isExp, all, false));
        giver.sendSystemMessage(msg(ChatFormatting.GREEN, "Offer sent to ", hl(receiver.getName().getString()), ": ",
                hl(desc), ". They have ", hl(ModConfig.get().timeoutSeconds), " seconds to respond.")
                .append(balance).append(cancelButton(trade)));
        receiver.sendSystemMessage(msg(ChatFormatting.GREEN, hl(giver.getName().getString()), " wants to give you ",
                hl(desc), ".").append(balance).append(viewQueueButton()));
    }

    public static void request(ServerPlayer requester, ServerPlayer target,
                               int amount, boolean isExp, boolean all, MinecraftServer server) {
        if (requester.getUUID().equals(target.getUUID())) {
            requester.sendSystemMessage(red("You cannot request from yourself."));
            return;
        }
        if (!bothAlive(requester, target)) {
            requester.sendSystemMessage(red("Trades need both players to be alive."));
            return;
        }

        // Levels are asked for as the XP it takes the requester to gain that many levels
        long storedAmount = amount;
        boolean storedIsExp = isExp;
        if (!isExp && !all) {
            storedAmount = rawXpCost(requester.experienceLevel + amount, amount);
            storedIsExp = true;
        }

        if (!all && actualCurrentXp(target) < storedAmount) {
            requester.sendSystemMessage(msg(ChatFormatting.RED, hl(target.getName().getString()),
                    " doesn't have enough XP for that (needs ", hl(storedAmount), " raw XP)."));
            return;
        }
        if (!roomFor(requester, target)) return;

        PendingTrade trade = queue(requester, target.getUUID(), requester.getUUID(), target.getUUID(),
                storedAmount, storedIsExp, all);

        String desc = isExp || all ? tradeDesc(storedAmount, storedIsExp, all)
                : amount + " level(s) (" + storedAmount + " raw XP, based on your level)";
        MutableComponent balance = balanceInfo(target, requester, xpToMove(target, storedAmount, storedIsExp, all, true));
        requester.sendSystemMessage(msg(ChatFormatting.GREEN, "Request sent to ", hl(target.getName().getString()), ": ",
                hl(desc), ". They have ", hl(ModConfig.get().timeoutSeconds), " seconds to respond.")
                .append(balance).append(cancelButton(trade)));
        target.sendSystemMessage(msg(ChatFormatting.GREEN, hl(requester.getName().getString()), " is requesting ",
                hl(desc), " from you. Your threshold of ", hl(PlayerDataStore.getThreshold(target.getUUID())),
                " levels limits how much you give.").append(balance).append(viewQueueButton()));
    }

    /** Checks both the sender's outgoing limit and the responder's queue. Tells the sender if either is full. */
    private static boolean roomFor(ServerPlayer initiator, ServerPlayer responder) {
        if (outgoing(initiator.getUUID()).size() >= ModConfig.get().maxOutgoing) {
            initiator.sendSystemMessage(msg(ChatFormatting.RED, "You already have ", hl(ModConfig.get().maxOutgoing),
                    " trades waiting. Cancel one with /exptrade cancel, or wait for an answer."));
            return false;
        }
        if (incomingCount(responder.getUUID()) >= ModConfig.get().maxQueueSize) {
            initiator.sendSystemMessage(red(responder.getName().getString() + "'s trade queue is full. Try again later."));
            return false;
        }
        return true;
    }

    private static PendingTrade queue(ServerPlayer initiator, UUID giverId, UUID receiverId, UUID responderId,
                                      long amount, boolean isExp, boolean all) {
        long expiresAt = System.currentTimeMillis() + ModConfig.get().timeoutSeconds * 1000L;
        PendingTrade trade = new PendingTrade(nextTradeId++, initiator.getUUID(), initiator.getName().getString(),
                giverId, receiverId, responderId, amount, isExp, all, expiresAt);
        pendingTrades.computeIfAbsent(responderId, k -> new ArrayList<>()).add(trade);
        return trade;
    }

    /** Accept the first trade in queue, or the first one from fromPlayerId if given. */
    public static void accept(ServerPlayer responder, UUID fromPlayerId, MinecraftServer server) {
        PendingTrade trade = pick(responder, fromPlayerId);
        if (trade != null) accept(responder, trade, server);
    }

    /** Accept one exact trade, as shown in the queue window. */
    public static void acceptById(ServerPlayer responder, long id, MinecraftServer server) {
        PendingTrade trade = findTradeById(responder.getUUID(), id);
        if (trade == null) responder.sendSystemMessage(red("That trade is no longer available."));
        else accept(responder, trade, server);
    }

    private static void accept(ServerPlayer responder, PendingTrade trade, MinecraftServer server) {
        removeTrade(trade);
        ServerPlayer giver = server.getPlayerList().getPlayer(trade.giverId());
        ServerPlayer receiver = server.getPlayerList().getPlayer(trade.receiverId());

        if (giver == null || receiver == null) {
            responder.sendSystemMessage(red("Trade cancelled: a player involved is no longer online."));
        } else if (!bothAlive(giver, receiver)) {
            notifyBoth(giver, receiver, red("Trade failed: both players need to be alive."));
        } else if (trade.isOffer()) {
            if (!hasEnough(giver, trade.amount(), trade.isExp(), trade.all())) {
                giver.sendSystemMessage(red("Trade failed: you no longer have enough XP."));
                receiver.sendSystemMessage(red("Trade failed: the giver no longer has enough XP."));
            } else {
                moveXp(giver, receiver, xpToMove(giver, trade.amount(), trade.isExp(), trade.all(), false), false);
            }
        } else {
            long full = xpToMove(giver, trade.amount(), trade.isExp(), trade.all(), false);
            long xp = xpToMove(giver, trade.amount(), trade.isExp(), trade.all(), true);
            if (xp <= 0) {
                giver.sendSystemMessage(red("Trade failed: you have no XP above your threshold of "
                        + PlayerDataStore.getThreshold(giver.getUUID()) + " levels."));
                receiver.sendSystemMessage(red("Trade failed: they have no XP above their threshold."));
            } else {
                moveXp(giver, receiver, xp, xp < full);
            }
        }
        notifyQueueRemaining(responder);
    }

    /** Decline the first trade in queue, or the first one from fromPlayerId if given. */
    public static void decline(ServerPlayer responder, UUID fromPlayerId, MinecraftServer server) {
        PendingTrade trade = pick(responder, fromPlayerId);
        if (trade != null) decline(responder, trade, server);
    }

    /** Decline one exact trade, as shown in the queue window. */
    public static void declineById(ServerPlayer responder, long id, MinecraftServer server) {
        PendingTrade trade = findTradeById(responder.getUUID(), id);
        if (trade == null) responder.sendSystemMessage(red("That trade is no longer available."));
        else decline(responder, trade, server);
    }

    private static void decline(ServerPlayer responder, PendingTrade trade, MinecraftServer server) {
        removeTrade(trade);
        responder.sendSystemMessage(red("Trade declined."));
        ServerPlayer initiator = server.getPlayerList().getPlayer(trade.initiatorId());
        if (initiator != null)
            initiator.sendSystemMessage(msg(ChatFormatting.RED, hl(responder.getName().getString()), " declined your trade."));
        notifyQueueRemaining(responder);
    }

    /** The first queued trade, or the first from one player. Tells the responder if there is none. */
    private static PendingTrade pick(ServerPlayer responder, UUID fromPlayerId) {
        List<PendingTrade> queue = pendingTrades.get(responder.getUUID());
        if (queue == null || queue.isEmpty()) {
            responder.sendSystemMessage(red("You have no pending trades."));
            return null;
        }
        if (fromPlayerId == null) return queue.getFirst();
        PendingTrade trade = findTradeFrom(responder.getUUID(), fromPlayerId);
        if (trade == null) responder.sendSystemMessage(red("No pending trade from that player."));
        return trade;
    }

    /** Cancel all of this player's outgoing trades, or only those to one player. */
    public static void cancel(ServerPlayer initiator, UUID toPlayerId, MinecraftServer server) {
        int count = cancelOutgoing(initiator, server, t -> toPlayerId == null || t.responderId().equals(toPlayerId));
        initiator.sendSystemMessage(count == 0
                ? red("You have no pending outgoing trade to cancel.")
                : msg(ChatFormatting.GREEN, "Cancelled ", hl(count), " trade(s)."));
    }

    /** Cancel one exact outgoing trade (the [Cancel] button). */
    public static void cancelById(ServerPlayer initiator, long id, MinecraftServer server) {
        int count = cancelOutgoing(initiator, server, t -> t.id() == id);
        initiator.sendSystemMessage(count == 0
                ? red("That trade is no longer pending.")
                : green("Trade cancelled."));
    }

    public static boolean hasPendingTrades(UUID playerId) {
        return incomingCount(playerId) > 0;
    }

    /** The player's incoming queue as rows for the queue window, oldest first. */
    static List<TradeQueueMenu.TradeRow> queueRows(ServerPlayer player, MinecraftServer server) {
        List<TradeQueueMenu.TradeRow> rows = new ArrayList<>();
        for (PendingTrade t : pendingTrades.getOrDefault(player.getUUID(), List.of())) {
            ServerPlayer initiatorPlayer = server.getPlayerList().getPlayer(t.initiatorId());
            GameProfile profile = initiatorPlayer != null
                    ? initiatorPlayer.getGameProfile()
                    : new GameProfile(t.initiatorId(), t.initiatorName());
            rows.add(new TradeQueueMenu.TradeRow(t.id(), profile, t.isOffer(),
                    tradeDesc(t.amount(), t.isExp(), t.all()), t.expiresAt()));
        }
        return rows;
    }

    /**
     * Opens the queue window. It then keeps itself up to date in place, so this is only
     * called again when the window has to change size.
     */
    public static void openQueueGui(ServerPlayer player, MinecraftServer server, int page) {
        List<TradeQueueMenu.TradeRow> rows = queueRows(player, server);
        if (rows.isEmpty()) {
            player.sendSystemMessage(gray("You have no pending trades."));
            return;
        }
        player.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new TradeQueueMenu(id, inv, player, server, rows.size(), page),
                text("Trade Queue", ChatFormatting.DARK_GRAY)));
    }

    public static void adminTransfer(ServerPlayer from, ServerPlayer to,
                                     int amount, boolean isExp, boolean all,
                                     CommandSourceStack source) {
        if (source.getPlayer() == null) {
            source.sendFailure(Component.literal("This command must be run by a player."));
            return;
        }
        if (from.getUUID().equals(to.getUUID())) {
            source.sendFailure(Component.literal("Cannot transfer to the same player."));
            return;
        }
        if (!bothAlive(from, to)) {
            source.sendFailure(Component.literal("Both players need to be alive."));
            return;
        }
        // Admin bypasses threshold
        if (!hasEnough(from, amount, isExp, all)) {
            source.sendFailure(Component.literal(from.getName().getString() + " does not have enough XP for that transfer."));
            return;
        }

        pendingAdminTransfers.put(source.getPlayer().getUUID(),
                new PendingAdminTransfer(from.getUUID(), to.getUUID(), amount, isExp, all));

        String desc = tradeDesc(amount, isExp, all);
        MutableComponent balance = balanceInfo(from, to, xpToMove(from, amount, isExp, all, false));
        source.sendSuccess(() -> msg(ChatFormatting.YELLOW, "Transfer ", desc, " from ", from.getName().getString(),
                " to ", to.getName().getString(), ".")
                .append(balance)
                .append(button("[Confirm]", ChatFormatting.GREEN, true, "/exptrade admin confirm", "Click to confirm this transfer"))
                .append(Component.literal(" "))
                .append(button("[Cancel]", ChatFormatting.RED, true, "/exptrade admin cancel", "Click to cancel this transfer")),
                false);
    }

    public static void adminConfirm(CommandSourceStack source, MinecraftServer server) {
        if (source.getPlayer() == null) {
            source.sendFailure(Component.literal("This command must be run by a player."));
            return;
        }
        PendingAdminTransfer pending = pendingAdminTransfers.remove(source.getPlayer().getUUID());
        if (pending == null) {
            source.sendFailure(Component.literal("You have no pending admin transfer to confirm."));
            return;
        }

        ServerPlayer from = server.getPlayerList().getPlayer(pending.fromId());
        ServerPlayer to = server.getPlayerList().getPlayer(pending.toId());
        if (from == null || to == null) {
            source.sendFailure(Component.literal("Transfer cancelled: a player involved is no longer online."));
            return;
        }
        if (!bothAlive(from, to)) {
            source.sendFailure(Component.literal("Transfer cancelled: both players need to be alive."));
            return;
        }
        // Admin bypasses threshold on confirm too
        if (!hasEnough(from, pending.amount(), pending.isExp(), pending.all())) {
            source.sendFailure(Component.literal(from.getName().getString() + " no longer has enough XP for that transfer."));
            return;
        }

        moveXp(from, to, xpToMove(from, pending.amount(), pending.isExp(), pending.all(), false), false);
        String desc = tradeDesc(pending.amount(), pending.isExp(), pending.all());
        source.sendSuccess(() -> msg(ChatFormatting.GREEN, "Transferred ", hl(desc), " from ",
                hl(from.getName().getString()), " to ", hl(to.getName().getString()), "."), true);
    }

    public static void adminCancel(CommandSourceStack source) {
        if (source.getPlayer() == null) {
            source.sendFailure(Component.literal("This command must be run by a player."));
            return;
        }
        if (pendingAdminTransfers.remove(source.getPlayer().getUUID()) == null) {
            source.sendFailure(Component.literal("You have no pending admin transfer to cancel."));
            return;
        }
        source.sendSuccess(() -> green("Admin transfer cancelled."), false);
    }

    public static void tick(MinecraftServer server) {
        if (pendingTrades.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, List<PendingTrade>>> mapIter = pendingTrades.entrySet().iterator();
        while (mapIter.hasNext()) {
            Map.Entry<UUID, List<PendingTrade>> entry = mapIter.next();
            Iterator<PendingTrade> queueIter = entry.getValue().iterator();
            while (queueIter.hasNext()) {
                PendingTrade trade = queueIter.next();
                if (now > trade.expiresAt()) {
                    queueIter.remove();
                    ServerPlayer initiator = server.getPlayerList().getPlayer(trade.initiatorId());
                    ServerPlayer responder = server.getPlayerList().getPlayer(trade.responderId());
                    String responderName = responder != null ? responder.getName().getString() : "the player";
                    String initiatorName = initiator != null ? initiator.getName().getString() : "a player";
                    if (initiator != null)
                        initiator.sendSystemMessage(msg(ChatFormatting.RED, "Your trade with ", hl(responderName), " has expired."));
                    if (responder != null)
                        responder.sendSystemMessage(msg(ChatFormatting.RED, "The trade from ", hl(initiatorName), " has expired."));
                }
            }
            if (entry.getValue().isEmpty()) mapIter.remove();
        }
    }

    // -------------------------------------------------------------------------
    // Text helpers
    // -------------------------------------------------------------------------

    static MutableComponent text(String s, ChatFormatting color) {
        return Component.literal(s).withStyle(color);
    }

    static MutableComponent red(String s)   { return text(s, ChatFormatting.RED); }
    static MutableComponent green(String s) { return text(s, ChatFormatting.GREEN); }
    static MutableComponent gray(String s)  { return text(s, ChatFormatting.GRAY); }

    /** A highlighted value inside a message. */
    static MutableComponent hl(Object value) {
        return text(String.valueOf(value), ChatFormatting.YELLOW);
    }

    /** A message: plain parts take the base color, components (such as hl) keep their own. */
    static MutableComponent msg(ChatFormatting base, Object... parts) {
        MutableComponent line = Component.empty();
        for (Object part : parts)
            line.append(part instanceof Component c ? c : text(String.valueOf(part), base));
        return line;
    }

    private static void notifyBoth(ServerPlayer a, ServerPlayer b, Component message) {
        a.sendSystemMessage(message);
        b.sendSystemMessage(message);
    }

    private static String tradeDesc(long amount, boolean isExp, boolean all) {
        if (all) return "all XP";
        if (isExp) return amount + " raw XP";
        return amount + " level(s)";
    }

    /** Before and after for both players, for the XP this trade would move right now. */
    private static MutableComponent balanceInfo(ServerPlayer giver, ServerPlayer receiver, long xp) {
        long giverXp = actualCurrentXp(giver);
        long recXp = actualCurrentXp(receiver);
        return Component.literal("\n")
                .append(balanceLine(giver, giverXp, giverXp - xp, ""))
                .append(Component.literal("\n"))
                .append(balanceLine(receiver, recXp, recXp + xp, "~"))
                .append(Component.literal("\n"));
    }

    private static MutableComponent balanceLine(ServerPlayer player, long before, long after, String approx) {
        return msg(ChatFormatting.GRAY, player.getName().getString() + ": ",
                hl(player.experienceLevel + " lvl"), " (", hl(before + " xp"), ") \u2192 ",
                hl(approx + levelForTotalXp(after) + " lvl"), " (", hl(approx + after + " xp"), ")");
    }

    private static MutableComponent button(String label, ChatFormatting color, boolean bold, String command, String hover) {
        return Component.literal(label).withStyle(s -> s
                .withColor(color)
                .withBold(bold)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    private static MutableComponent viewQueueButton() {
        return button("[View Queue]", ChatFormatting.YELLOW, true, "/exptrade pending", "Click to open your trade queue");
    }

    private static MutableComponent cancelButton(PendingTrade trade) {
        return button("[Cancel]", ChatFormatting.GRAY, false, "/exptrade cancel id " + trade.id(), "Click to cancel this trade");
    }
}
