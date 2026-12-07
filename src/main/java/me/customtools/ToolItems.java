package me.customtools;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Item creation, PDC tagging and lore. Only items tagged here get abilities (renamed fakes do nothing). */
public final class ToolItems {
    public static final int MAX_SHARPNESS = 10;
    public static final int FIRST_SHARPNESS = 6;

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private static NamespacedKey key;

    private ToolItems() {}

    /** The key keeps the old "customtools" namespace so tools crafted before the merge still work. */
    public static void init() {
        key = NamespacedKey.fromString("customtools:tool_type");
    }

    /** "&7text" -> non-italic Component. */
    public static Component line(String legacy) {
        return LEGACY.deserialize(legacy).decoration(TextDecoration.ITALIC, false);
    }

    // Registry lookup (not Enchantment.SHARPNESS) so one jar works on 1.20.x and 1.21.x.
    public static Enchantment sharpness() { return Registry.ENCHANTMENT.get(NamespacedKey.minecraft("sharpness")); }
    public static Enchantment unbreaking() { return Registry.ENCHANTMENT.get(NamespacedKey.minecraft("unbreaking")); }

    /** The custom type of this item, or null if it is not a genuine tagged tool. */
    public static ToolType getType(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        ToolType t = id == null ? null : ToolType.byId(id);
        return t != null && t.material() == item.getType() ? t : null;
    }

    /** A fresh custom tool (used by /customtools give and as the recipe's displayed result). */
    public static ItemStack create(ToolType type) {
        return buildCraftResult(type, new ItemStack(type.material()));
    }

    /**
     * Result of crafting with {@code center} in the middle slot, or null when crafting must be blocked
     * (sword already Sharpness X, or a non-sword tool that is already custom).
     * Copies enchantments, durability, name and lore from the center tool.
     */
    public static ItemStack buildCraftResult(ToolType type, ItemStack center) {
        if (center == null || center.getType() != type.material()) return null;

        ItemStack result = center.clone();
        result.setAmount(1);
        ItemMeta meta = result.getItemMeta();

        int level = 0;
        if (type == ToolType.SWORD) {
            int current = center.getEnchantmentLevel(sharpness());
            if (current >= MAX_SHARPNESS) return null;
            level = current == 0 ? FIRST_SHARPNESS : current + 1;
            meta.addEnchant(sharpness(), level, true);
        } else if (getType(center) != null) {
            return null; // already custom: no double-crafting
        }

        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, type.id());
        if (!meta.hasDisplayName()) meta.displayName(line(type.defaultName()));

        // Keep the player's own lore, replace our ability lines.
        List<Component> lore = new ArrayList<>();
        if (meta.hasLore()) {
            for (Component c : meta.lore()) if (!isOurLine(PLAIN.serialize(c))) lore.add(c);
        }
        for (String s : loreFor(type, level)) lore.add(line(s));
        meta.lore(lore);

        result.setItemMeta(meta);
        return result;
    }

    private static List<String> loreFor(ToolType type, int sharpness) {
        if (type != ToolType.SWORD) return type.lore();
        return List.of(
                "&7Khả năng: &eNâng cấp Sắc Bén +1 cấp &7(Tối đa cấp " + MAX_SHARPNESS + ")",
                "&7Cấp Sắc Bén hiện tại: &c" + sharpness + "/" + MAX_SHARPNESS);
    }

    private static boolean isOurLine(String plain) {
        return plain.startsWith("Khả năng:") || plain.startsWith("(Giữ Shift") || plain.startsWith("Cấp Sắc Bén hiện tại");
    }
}
