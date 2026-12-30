package net.lunix.exptrade;

import com.mojang.authlib.GameProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;

import java.util.List;

/**
 * One trade per row. When the queue has more trades than the window has rows, the
 * bottom row holds page buttons.
 *
 * The window updates in place (once a second, and after every click) instead of being
 * reopened, because reopening a window moves the player's mouse to the middle. It is
 * only reopened when it has to grow.
 */
public class TradeQueueMenu extends AbstractContainerMenu {

    public record TradeRow(long id, GameProfile initiatorProfile, boolean isOffer,
                           String description, long expiresAt) {
        public String initiatorName() { return initiatorProfile.name(); }
    }

    private static final int MAX_ROWS = 6;
    private static final int PREV_COL = 0, PAGE_COL = 4, NEXT_COL = 8;

    private static MenuType<?> menuType(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }

    private static int rowsFor(int trades) {
        return Math.clamp(trades, 1, MAX_ROWS);
    }

    private final ServerPlayer viewer;
    private final MinecraftServer server;
    /** Fixed for the life of the window. */
    private final int rows;
    private final SimpleContainer container;
    private int page;
    private int pages = 1;
    /** The trades on the current page, top to bottom. */
    private List<TradeRow> shown = List.of();
    private int tickCount = 0;

    public TradeQueueMenu(int containerId, Inventory playerInventory, ServerPlayer viewer,
                          MinecraftServer server, int trades, int page) {
        super(menuType(rowsFor(trades)), containerId);
        this.viewer = viewer;
        this.server = server;
        this.rows = rowsFor(trades);
        this.page = page;
        this.container = new SimpleContainer(rows * 9);

        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < 9; col++) {
                final int index = row * 9 + col;
                addSlot(new Slot(container, index, 8 + col * 18, 18 + row * 18, Slot.Section.CONTAINER) {
                    @Override public boolean mayPickup(Player p) { return false; }
                    @Override public boolean mayPlace(ItemStack s) { return false; }
                });
            }
        }

        // Player inventory rows
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, rows * 18 + 13 + row * 18, Slot.Section.INVENTORY));
            }
        }
        // Hotbar
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, 8 + col * 18, rows * 18 + 71, Slot.Section.HOTBAR));
        }

        refresh();
    }

    /** Whether this window is too small for the queue as it is now. */
    private boolean tooSmall(int trades) {
        return trades > rows && rows < 2;
    }

    /** Rebuilds the contents from the live queue, keeping the window and the mouse where they are. */
    private void refresh() {
        List<TradeRow> all = TradeManager.queueRows(viewer, server);
        boolean paged = all.size() > rows;
        int perPage = paged ? Math.max(1, rows - 1) : rows;
        pages = Math.max(1, (all.size() + perPage - 1) / perPage);
        page = Math.clamp(page, 0, pages - 1);
        int start = page * perPage;
        shown = all.subList(Math.min(start, all.size()), Math.min(all.size(), start + perPage));

        container.clearContent();
        for (int r = 0; r < shown.size(); r++) fillRow(r, shown.get(r));

        if (paged && rows >= 2) {
            int nav = (rows - 1) * 9;
            if (page > 0)
                container.setItem(nav + PREV_COL, named(new ItemStack(Items.ARROW),
                        Component.literal("Previous page").withStyle(ChatFormatting.YELLOW)));
            container.setItem(nav + PAGE_COL, named(new ItemStack(Items.BOOK),
                    Component.literal("Page " + (page + 1) + " of " + pages + " (" + all.size() + " of "
                            + ModConfig.get().maxQueueSize + " trades)").withStyle(ChatFormatting.GRAY)));
            if (page < pages - 1)
                container.setItem(nav + NEXT_COL, named(new ItemStack(Items.ARROW),
                        Component.literal("Next page").withStyle(ChatFormatting.YELLOW)));
        }
    }

    private static ItemStack named(ItemStack stack, Component name) {
        stack.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(s -> s.withItalic(false)));
        return stack;
    }

    private static Component plain(String s, ChatFormatting color) {
        return Component.literal(s).withStyle(color).withStyle(st -> st.withItalic(false));
    }

    private void fillRow(int r, TradeRow trade) {
        int base = r * 9;

        // Slot 0: clock, time left in seconds
        long remainingSecs = Math.max(0, (trade.expiresAt() - System.currentTimeMillis()) / 1000);
        container.setItem(base, named(new ItemStack(Items.CLOCK),
                Component.literal(remainingSecs + "s remaining").withStyle(ChatFormatting.YELLOW)));

        // Slot 1: the initiator's head
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(trade.initiatorProfile()));
        container.setItem(base + 1, named(head, Component.literal(trade.initiatorName()).withStyle(ChatFormatting.YELLOW)));

        // Slot 2: water bucket = offer, empty bucket = request
        container.setItem(base + 2, trade.isOffer()
                ? named(new ItemStack(Items.WATER_BUCKET), Component.literal("Offer").withStyle(ChatFormatting.AQUA))
                : named(new ItemStack(Items.BUCKET), Component.literal("Request").withStyle(ChatFormatting.BLUE)));

        // Slot 3: paper, trade details
        ItemStack paper = named(new ItemStack(Items.PAPER), Component.literal("Trade Details").withStyle(ChatFormatting.YELLOW));
        paper.set(DataComponents.LORE, new ItemLore(List.of(
                Component.empty().append(plain("From: ", ChatFormatting.GRAY)).append(plain(trade.initiatorName(), ChatFormatting.YELLOW)),
                Component.empty().append(plain("Type: ", ChatFormatting.GRAY)).append(plain(trade.isOffer() ? "Offer" : "Request", ChatFormatting.YELLOW)),
                Component.empty().append(plain("Amount: ", ChatFormatting.GRAY)).append(plain(trade.description(), ChatFormatting.WHITE))
        )));
        container.setItem(base + 3, paper);

        // Slots 4 to 6: intentionally empty

        // Slot 7: recovery compass, accept
        container.setItem(base + 7, named(new ItemStack(Items.RECOVERY_COMPASS),
                Component.literal("Accept").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)));

        // Slot 8: compass, decline
        container.setItem(base + 8, named(new ItemStack(Items.COMPASS),
                Component.literal("Decline").withStyle(ChatFormatting.RED, ChatFormatting.BOLD)));
    }

    @Override
    public void broadcastChanges() {
        // Once a second: clocks count down, expired trades drop off, new ones appear
        if (++tickCount % 20 == 0) refresh();
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slotId, int button, ContainerInput clickType, Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        if (slotId < 0 || slotId >= rows * 9) return;

        int row = slotId / 9;
        int col = slotId % 9;

        if (pages > 1 && rows >= 2 && row == rows - 1) {
            if (col == PREV_COL && page > 0) { page--; refresh(); }
            else if (col == NEXT_COL && page < pages - 1) { page++; refresh(); }
            return;
        }
        if (row >= shown.size()) return;

        long id = shown.get(row).id();
        if (col == 7) TradeManager.acceptById(sp, id, server);
        else if (col == 8) TradeManager.declineById(sp, id, server);
        else return; // All other slots: intentionally blocked
        afterAnswer(sp);
    }

    private void afterAnswer(ServerPlayer sp) {
        int left = TradeManager.queueRows(sp, server).size();
        if (left == 0) sp.closeContainer();
        else if (tooSmall(left)) TradeManager.openQueueGui(sp, server, page);
        else refresh();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }
}
