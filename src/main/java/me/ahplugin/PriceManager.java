package me.ahplugin;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Sell price = /ah market price x (1 - discount). The base is the market price, never the average of
 * player listings, so nobody can sell to the server at a price they inflated themselves on /ah.
 */
public class PriceManager {
    private final AuctionManager auctions;
    private final double discount;
    private final Set<Material> blacklist = EnumSet.noneOf(Material.class);

    public PriceManager(Main plugin, AuctionManager auctions) {
        this.auctions = auctions;
        this.discount = Math.max(0, Math.min(1, plugin.getConfig().getDouble("sell.discount", 0.15)));
        List<String> names = plugin.getConfig().getStringList("sell.blacklist");
        for (String n : names) {
            Material m = Material.matchMaterial(n);
            if (m != null) blacklist.add(m);
        }
    }

    public int discountPercent() {
        return (int) Math.round(discount * 100);
    }

    /** Sell price of ONE item, or 0 if it cannot be sold. */
    public double unitPrice(ItemStack item) {
        if (item == null || item.getType().isAir() || blacklist.contains(item.getType())) return 0;
        double ah = auctions.marketPrice(item.getType());
        if (ah <= 0) return 0;
        // Only plain items: enchanted, renamed, custom tools, shulkers with contents... are refused, never deleted.
        if (!item.isSimilar(new ItemStack(item.getType()))) return 0;
        return Math.floor(ah * (1 - discount) * 100) / 100;
    }
}
