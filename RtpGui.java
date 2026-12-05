package me.enchanted.rtp;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Server-side chest menus (vanilla clients need no mod). Items can never be taken out:
 * the 27 menu slots refuse pickup/placing and a click is used as the "button press".
 */
public final class RtpGui {
    private static final class ButtonSlot extends Slot {
        private final Runnable action;
        private long last;
        ButtonSlot(Container c, int i, int x, int y, Runnable action) { super(c, i, x, y); this.action = action; }
        @Override public boolean mayPlace(ItemStack s) { return false; }
        @Override public boolean mayPickup(Player p) {
            long now = System.currentTimeMillis();
            if (action != null && now - last > 250) { last = now; EnchantedRtp.later(action); }
            return false;
        }
    }

    private static final class Menu extends AbstractContainerMenu {
        Menu(int id, Inventory inv, Container c, Map<Integer, Runnable> actions) {
            super(MenuType.GENERIC_9x3, id);
            for (int i = 0; i < 27; i++) addSlot(new ButtonSlot(c, i, 8 + (i % 9) * 18, 18 + (i / 9) * 18, actions.get(i)));
            for (int r = 0; r < 3; r++) for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + r * 9 + 9, 8 + col * 18, 84 + r * 18));
            for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 8 + col * 18, 142));
        }
        @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
        @Override public boolean stillValid(Player p) { return true; }
    }

    private static final int[] SLOTS = {11, 13, 15};

    private static Component nm(String t) { return Component.literal(t).withStyle(s -> s.withItalic(false)); }

    private static ItemStack item(Item it, String name, String... lore) {
        ItemStack s = new ItemStack(it);
        s.set(DataComponents.CUSTOM_NAME, nm(name));
        s.set(DataComponents.LORE, new ItemLore(Arrays.stream(lore).map(RtpGui::nm).toList()));
        return s;
    }

    private void show(ServerPlayer p, String title, Container c, Map<Integer, Runnable> actions) {
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> new Menu(id, inv, c, actions), Component.literal(title)));
    }

    private Container base() {
        Container c = new SimpleContainer(27);
        ItemStack filler = item(Items.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) c.setItem(i, filler.copy());
        return c;
    }

    /** /rtp: pick a dimension. */
    public void open(ServerPlayer p) {
        Container c = base();
        c.setItem(11, item(Items.GRASS_BLOCK, "§a§lOverworld", "§7Teleport to a random spot", "§7in the Overworld.", "", "§eClick to choose a radius!"));
        c.setItem(13, item(Items.NETHERITE_BLOCK, "§c§lNether", "§7Teleport to a random spot", "§7in the Nether.", "", "§eClick to choose a radius!"));
        c.setItem(15, item(Items.END_STONE, "§d§lEnd", "§7Teleport to a random spot on", "§7the outer End islands.", "", "§eClick to choose a radius!"));
        Map<Integer, Runnable> a = new HashMap<>();
        a.put(11, () -> openRadius(p, RandomTeleport.Mode.OVERWORLD));
        a.put(13, () -> openRadius(p, RandomTeleport.Mode.NETHER));
        a.put(15, () -> openRadius(p, RandomTeleport.Mode.END));
        show(p, "§8§lRandom Teleport", c, a);
        Msg.sound(p, SoundEvents.CHEST_OPEN, 0.7f, 1.2f);
    }

    /** Second menu: pick how far from the centre (0,0): 1k / 10k / 100k. */
    private void openRadius(ServerPlayer p, RandomTeleport.Mode mode) {
        Container c = base();
        Item[] icons = {Items.LIME_CONCRETE, Items.YELLOW_CONCRETE, Items.RED_CONCRETE};
        String[] col = {"§a", "§e", "§c"}, tag = {"Near", "Far", "Extreme"};
        Map<Integer, Runnable> a = new HashMap<>();
        for (int i = 0; i < 3; i++) {
            int r = Cfg.I.radii[i];
            c.setItem(SLOTS[i], item(icons[i], col[i] + "§l" + RandomTeleport.fmt(r) + " Radius", "§7" + tag[i],
                    "§7Random spot within §f" + String.format("%,d", r) + "§7 blocks",
                    "§7of the centre §8(0, 0)§7.",
                    mode == RandomTeleport.Mode.END ? "§5Outer islands only." : "", "", "§eClick to teleport!"));
            a.put(SLOTS[i], () -> { p.closeContainer(); EnchantedRtp.RTP.start(p, mode, r); });
        }
        c.setItem(22, item(Items.ARROW, "§7Back"));
        a.put(22, () -> open(p));
        show(p, "§8§lRTP • " + mode.label, c, a);
        Msg.sound(p, SoundEvents.UI_BUTTON_CLICK, 0.7f, 1.3f);
    }
}
