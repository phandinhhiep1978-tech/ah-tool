package me.ahplugin;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** /sellfast limits, /sell statistics and the reclaim storage (sell.yml). */
public class SellData {
    public static final class Stat {
        public String name;
        public double earned;
        public long items;
        public int sales;
    }

    private final Main plugin;
    private final Map<UUID, Double> sellFast = new HashMap<>();
    private final Map<UUID, Stat> stats = new HashMap<>();
    private final Map<UUID, List<String>> reclaim = new HashMap<>();
    private boolean saveScheduled;

    public SellData(Main plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "sell.yml");
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection f = y.getConfigurationSection("sellfast");
        if (f != null) for (String k : f.getKeys(false)) {
            try { sellFast.put(UUID.fromString(k), f.getDouble(k)); } catch (IllegalArgumentException ignored) { }
        }
        ConfigurationSection s = y.getConfigurationSection("stats");
        if (s != null) for (String k : s.getKeys(false)) {
            try {
                Stat st = new Stat();
                st.name = s.getString(k + ".name", "?");
                st.earned = s.getDouble(k + ".earned");
                st.items = s.getLong(k + ".items");
                st.sales = s.getInt(k + ".sales");
                stats.put(UUID.fromString(k), st);
            } catch (IllegalArgumentException ignored) { }
        }
        ConfigurationSection r = y.getConfigurationSection("reclaim");
        if (r != null) for (String k : r.getKeys(false)) {
            try { reclaim.put(UUID.fromString(k), new ArrayList<>(r.getStringList(k))); } catch (IllegalArgumentException ignored) { }
        }
    }

    // ------------------------------------------------------------------ /sellfast

    public double getSellFast(UUID id) {
        return sellFast.getOrDefault(id, 0d);
    }

    public void setSellFast(UUID id, double limit) {
        if (limit > 0) sellFast.put(id, limit);
        else sellFast.remove(id);
        markDirty();
    }

    // ------------------------------------------------------------------ stats

    public void recordSale(Player p, double total, long items) {
        Stat st = stats.computeIfAbsent(p.getUniqueId(), k -> new Stat());
        st.name = p.getName();
        st.earned += total;
        st.items += items;
        st.sales++;
        markDirty();
    }

    public Stat stat(UUID id) {
        return stats.get(id);
    }

    public List<Stat> top(int n) {
        return stats.values().stream().sorted(Comparator.comparingDouble((Stat s) -> s.earned).reversed()).limit(n).toList();
    }

    // ------------------------------------------------------------------ reclaim storage (items that did not fit when a player left)

    public void addReclaim(UUID id, ItemStack item) {
        reclaim.computeIfAbsent(id, k -> new ArrayList<>())
                .add(Base64.getEncoder().encodeToString(item.serializeAsBytes()));
        save(false);
    }

    public List<ItemStack> takeReclaim(UUID id) {
        List<String> raw = reclaim.remove(id);
        List<ItemStack> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw) {
            try { out.add(ItemStack.deserializeBytes(Base64.getDecoder().decode(s))); }
            catch (Exception e) { plugin.getLogger().warning("Broken reclaim item skipped: " + e.getMessage()); }
        }
        save(false);
        return out;
    }

    // ------------------------------------------------------------------ saving

    private void markDirty() {
        if (saveScheduled) return;
        saveScheduled = true;
        Bukkit.getScheduler().runTaskLater(plugin, () -> { saveScheduled = false; save(false); }, 100L);
    }

    /** Snapshot on the main thread, disk write async (sync on shutdown). */
    public void save(boolean sync) {
        YamlConfiguration y = new YamlConfiguration();
        sellFast.forEach((id, v) -> y.set("sellfast." + id, v));
        stats.forEach((id, st) -> {
            y.set("stats." + id + ".name", st.name);
            y.set("stats." + id + ".earned", st.earned);
            y.set("stats." + id + ".items", st.items);
            y.set("stats." + id + ".sales", st.sales);
        });
        reclaim.forEach((id, list) -> { if (!list.isEmpty()) y.set("reclaim." + id, list); });
        String yaml = y.saveToString();

        Runnable write = () -> {
            try {
                plugin.getDataFolder().mkdirs();
                Files.writeString(new File(plugin.getDataFolder(), "sell.yml").toPath(), yaml, StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().severe("Could not save sell.yml: " + e.getMessage());
            }
        };
        if (sync || !plugin.isEnabled()) write.run();
        else Bukkit.getScheduler().runTaskAsynchronously(plugin, write);
    }
}
