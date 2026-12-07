package me.ahplugin;

import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryCloseEvent.Reason;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static me.ahplugin.AuctionManager.line;

/**
 * /sell GUI + confirmation GUI.
 * Anti-dupe rules: items only ever live in (a) the GUI inventory, or (b) the {@code pending} map.
 * Every exit path drains one of them exactly once (clear the slot / remove from the map FIRST, then act),
 * so an item can be sold, or returned, but never both and never lost.
 */
public class SellGuiListener implements Listener {
    private static final int CONFIRM_SLOT = 53;

    static final class SellHolder implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    static final class SellConfirmHolder implements InventoryHolder {
        Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }

    private static final class Pending {
        final List<ItemStack> items;
        final double total;
        Pending(List<ItemStack> items, double total) { this.items = items; this.total = total; }
    }

    private final Main plugin;
    private final Economy econ;
    private final PriceManager prices;
    private final SellData data;
    private final NamespacedKey previewKey;
    private final Map<UUID, Inventory> openSell = new HashMap<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private boolean shuttingDown;

    public SellGuiListener(Main plugin, Economy econ, PriceManager prices, SellData data) {
        this.plugin = plugin;
        this.econ = econ;
        this.prices = prices;
        this.data = data;
        this.previewKey = new NamespacedKey(plugin, "sell_preview");
    }

    // ------------------------------------------------------------------ opening

    public void openSell(Player p) {
        if (p.getGameMode() == GameMode.CREATIVE) {
            p.sendMessage(line("&cKhông thể dùng /sell trong chế độ Creative."));
            return;
        }
        if (pending.containsKey(p.getUniqueId())) return;
        SellHolder holder = new SellHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, Component.text("BÁN VẬT PHẨM (/SELL)"));
        holder.inv = inv;
        inv.setItem(CONFIRM_SLOT, pane(0));
        openSell.put(p.getUniqueId(), inv);
        p.openInventory(inv);
    }

    private void openConfirm(Player p, Pending pd) {
        SellConfirmHolder holder = new SellConfirmHolder();
        Inventory inv = Bukkit.createInventory(holder, 27, Component.text("ĐƠN HÀNG -> XÁC NHẬN"));
        holder.inv = inv;
        String total = NumberUtil.format(pd.total);

        inv.setItem(11, button(Material.RED_STAINED_GLASS_PANE, "&c&lTỪ CHỐI / HỦY BÁN",
                "&7Nhấn để hủy và nhận lại toàn bộ vật phẩm"));

        long count = 0;
        for (ItemStack it : pd.items) count += it.getAmount();
        ItemStack icon = new ItemStack(pd.items.get(0).getType());
        ItemMeta meta = icon.getItemMeta();
        meta.displayName(line("&e" + count + " vật phẩm đang bán"));
        meta.lore(List.of(line("&aTổng tiền nhận được: $" + total)));
        icon.setItemMeta(meta);
        inv.setItem(13, icon);

        inv.setItem(15, button(Material.LIME_STAINED_GLASS_PANE, "&a&lĐỒNG Ý BÁN",
                "&7Nhấn để xác nhận bán nhận &a$" + total));
        p.openInventory(inv);
    }

    private ItemStack pane(double total) {
        return button(Material.LIME_STAINED_GLASS_PANE, "&a&lXÁC NHẬN BÁN",
                "&7Tổng giá trị: &a$" + NumberUtil.format(total),
                "&7(Giá đã giảm " + prices.discountPercent() + "% so với giá trung bình trên /ah)",
                "&eNhấn vào đây hoặc nhấn phím [E] (đóng túi đồ) để bán!");
    }

    private static ItemStack button(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(line(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(line(s));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    // ------------------------------------------------------------------ live green price preview

    private void addPreview(ItemStack it, String text) {
        ItemMeta m = it.getItemMeta();
        List<Component> lore = m.hasLore() ? new ArrayList<>(m.lore()) : new ArrayList<>();
        lore.add(line(text));
        m.lore(lore);
        m.getPersistentDataContainer().set(previewKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
    }

    /** Removes the temporary preview line (marked with a PDC tag). Returns true if the item changed. */
    private boolean strip(ItemStack it) {
        if (it == null || it.getType().isAir() || !it.hasItemMeta()) return false;
        ItemMeta m = it.getItemMeta();
        if (!m.getPersistentDataContainer().has(previewKey, PersistentDataType.BYTE)) return false;
        m.getPersistentDataContainer().remove(previewKey);
        List<Component> lore = m.lore();
        if (lore != null && !lore.isEmpty()) {
            lore = new ArrayList<>(lore);
            lore.remove(lore.size() - 1);
            m.lore(lore.isEmpty() ? null : lore);
        }
        it.setItemMeta(m);
        return true;
    }

    private void stripPlayer(Player p) {
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            if (strip(it)) p.getInventory().setItem(i, it);
        }
        ItemStack cursor = p.getItemOnCursor();
        if (strip(cursor)) p.setItemOnCursor(cursor);
    }

    private void refresh(Player p, Inventory inv) {
        if (!p.isOnline() || openSell.get(p.getUniqueId()) != inv) return;
        double total = 0;
        int pct = prices.discountPercent();
        for (int i = 0; i < CONFIRM_SLOT; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            strip(it);
            double unit = prices.unitPrice(it);
            if (unit > 0) {
                double stack = Math.floor(unit * it.getAmount() * 100) / 100;
                total += stack;
                addPreview(it, "&aGiá bán: $" + NumberUtil.format(stack)
                        + " &7($" + NumberUtil.format(unit) + "/cái - giảm " + pct + "% so với /ah)");
            } else {
                addPreview(it, "&cKhông thể bán vật phẩm này");
            }
            inv.setItem(i, it);
        }
        inv.setItem(CONFIRM_SLOT, pane(Math.floor(total * 100) / 100));
        stripPlayer(p); // items just taken out must not keep the green line
    }

    // ------------------------------------------------------------------ clicks / drags

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        InventoryHolder holder = e.getInventory().getHolder();
        if (holder instanceof SellConfirmHolder) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p && e.getClickedInventory() == e.getInventory()) {
                if (e.getSlot() == 11) { returnPending(p, "&eĐã hủy bán. Vật phẩm đã được trả lại."); later(p::closeInventory); }
                else if (e.getSlot() == 15) { acceptPending(p); later(p::closeInventory); }
            }
            return;
        }
        if (!(holder instanceof SellHolder) || !(e.getWhoClicked() instanceof Player p)) return;

        // Double-click "collect to cursor" could pull the confirm pane out of the GUI.
        if (e.getClick() == ClickType.DOUBLE_CLICK || e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        Inventory inv = e.getInventory();
        if (e.getClickedInventory() == inv && e.getSlot() == CONFIRM_SLOT) {
            e.setCancelled(true);
            sellClick(p, inv);
            return;
        }
        later(() -> refresh(p, inv));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder holder = e.getInventory().getHolder();
        if (holder instanceof SellConfirmHolder) {
            e.setCancelled(true);
        } else if (holder instanceof SellHolder && e.getWhoClicked() instanceof Player p) {
            if (e.getRawSlots().contains(CONFIRM_SLOT)) {
                e.setCancelled(true);
                return;
            }
            Inventory inv = e.getInventory();
            later(() -> refresh(p, inv));
        }
    }

    private void sellClick(Player p, Inventory inv) {
        List<ItemStack> items = drain(inv);
        if (items.isEmpty()) {
            p.sendMessage(line("&cHãy đặt vật phẩm cần bán vào bảng trước!"));
            return;
        }
        later(p::closeInventory); // queued BEFORE the confirm GUI so the order is: close, then open
        beginSale(p, items);
    }

    // ------------------------------------------------------------------ closing

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        InventoryHolder holder = e.getInventory().getHolder();

        if (holder instanceof SellHolder) {
            openSell.remove(p.getUniqueId());
            stripPlayer(p);
            List<ItemStack> items = drain(e.getInventory());
            if (items.isEmpty()) return;
            Reason r = e.getReason();
            if (shuttingDown || r == Reason.DEATH || r == Reason.DISCONNECT || r == Reason.UNLOADED) {
                giveBack(p, items, r == Reason.DISCONNECT || shuttingDown);
            } else {
                beginSale(p, items); // E / ESC with items inside = sell
            }
        } else if (holder instanceof SellConfirmHolder) {
            returnPending(p, "&eĐã hủy bán. Vật phẩm đã được trả lại.");
        }
    }

    // ------------------------------------------------------------------ sale logic

    /** Takes every item out of slots 0-52 (clean, no preview line). The GUI is empty afterwards. */
    private List<ItemStack> drain(Inventory inv) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < CONFIRM_SLOT; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.getType().isAir()) continue;
            ItemStack copy = it.clone();
            strip(copy);
            out.add(copy);
            inv.setItem(i, null);
        }
        return out;
    }

    private void beginSale(Player p, List<ItemStack> items) {
        List<ItemStack> sellable = new ArrayList<>();
        List<ItemStack> rejected = new ArrayList<>();
        double total = 0;
        for (ItemStack it : items) {
            double unit = prices.unitPrice(it);
            if (unit > 0) {
                sellable.add(it);
                total += Math.floor(unit * it.getAmount() * 100) / 100;
            } else {
                rejected.add(it);
            }
        }
        total = Math.floor(total * 100) / 100;

        if (!rejected.isEmpty()) {
            giveBack(p, rejected, false);
            p.sendMessage(line("&eMột số vật phẩm không thể bán đã được trả lại."));
        }
        if (sellable.isEmpty()) return;

        double limit = data.getSellFast(p.getUniqueId());
        if (limit > 0 && total <= limit) {
            completeSale(p, sellable, total, true);
            return;
        }
        Pending old = pending.put(p.getUniqueId(), new Pending(sellable, total));
        if (old != null) giveBack(p, old.items, false); // never overwrite (= delete) an older pending sale
        if (!shuttingDown) {
            Pending mine = pending.get(p.getUniqueId());
            later(() -> {
                if (p.isOnline() && pending.get(p.getUniqueId()) == mine) openConfirm(p, mine);
            });
        }
    }

    private void acceptPending(Player p) {
        Pending pd = pending.remove(p.getUniqueId()); // one-shot: a second click gets null
        if (pd != null) completeSale(p, pd.items, pd.total, false);
    }

    private void returnPending(Player p, String message) {
        Pending pd = pending.remove(p.getUniqueId());
        if (pd == null) return;
        giveBack(p, pd.items, false);
        p.sendMessage(line(message));
    }

    /** Money first, items vanish only after the deposit succeeded. */
    private void completeSale(Player p, List<ItemStack> items, double total, boolean fast) {
        EconomyResponse r = econ.depositPlayer(p, total);
        if (!r.transactionSuccess()) {
            giveBack(p, items, false);
            p.sendMessage(line("&cKhông thể trả tiền, vật phẩm đã được trả lại."));
            return;
        }
        long count = 0;
        for (ItemStack it : items) count += it.getAmount();
        data.recordSale(p, total, count);
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
        String money = NumberUtil.format(total);
        p.sendMessage(line(fast
                ? "&a[SellFast] Đã bán nhanh vật phẩm và nhận được &f$" + money + "&a!"
                : "&aĐã bán vật phẩm và nhận được &f$" + money + "&a!"));
    }

    /** Back into the inventory; what does not fit is dropped at the feet, or saved for next login if leaving. */
    private void giveBack(Player p, List<ItemStack> items, boolean leaving) {
        for (ItemStack it : items) {
            for (ItemStack left : p.getInventory().addItem(it).values()) {
                if (leaving) data.addReclaim(p.getUniqueId(), left);
                else p.getWorld().dropItem(p.getLocation(), left);
            }
        }
    }

    // ------------------------------------------------------------------ quit / join / shutdown

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        returnEverything(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        stripPlayer(p);
        List<ItemStack> back = data.takeReclaim(p.getUniqueId());
        if (!back.isEmpty()) {
            giveBack(p, back, false);
            p.sendMessage(line("&e[Sell] Bạn đã nhận lại vật phẩm chưa kịp trả lần trước."));
        }
    }

    private void returnEverything(Player p) {
        Inventory inv = openSell.remove(p.getUniqueId());
        if (inv != null) giveBack(p, drain(inv), true);
        Pending pd = pending.remove(p.getUniqueId());
        if (pd != null) giveBack(p, pd.items, true);
        stripPlayer(p);
    }

    /** Called from onDisable: nothing is lost on /stop or /reload. */
    public void shutdown() {
        shuttingDown = true;
        for (Player p : Bukkit.getOnlinePlayers()) returnEverything(p);
    }
}
