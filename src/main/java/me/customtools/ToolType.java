package me.customtools;

import org.bukkit.Material;

import java.util.List;

/** The 5 custom tools: id (used in PDC, recipe key and command), base material, default name, lore. */
public enum ToolType {
    // Sword lore is dynamic (shows current Sharpness), see ToolItems.loreFor.
    SWORD("sword", Material.NETHERITE_SWORD, "&6Netherite Sword", List.of()),
    AXE("axe", Material.NETHERITE_AXE, "&6Netherite Axe", List.of(
            "&7Khả năng: &aChặt toàn bộ cây & lá cây",
            "&7(Giữ Shift để chặt từng block)")),
    PICKAXE("pickaxe", Material.NETHERITE_PICKAXE, "&6Netherite Pickaxe", List.of(
            "&7Khả năng: &bĐào 3x3",
            "&7(Giữ Shift khi đào xuống để đào 3x3 theo hướng cắm xuống)")),
    SHOVEL("shovel", Material.NETHERITE_SHOVEL, "&6Netherite Shovel", List.of(
            "&7Khả năng: &eĐào đất/cát 3x3",
            "&7(Giữ Shift để đào 1x1)")),
    HOE("hoe", Material.NETHERITE_HOE, "&6Netherite Hoe", List.of(
            "&7Khả năng: &aCuốc đất 3x3 & Thu hoạch 3x3",
            "&7(Giữ Shift để cuốc 1x1)"));

    private final String id;
    private final Material material;
    private final String defaultName;
    private final List<String> lore;

    ToolType(String id, Material material, String defaultName, List<String> lore) {
        this.id = id;
        this.material = material;
        this.defaultName = defaultName;
        this.lore = lore;
    }

    public String id() { return id; }
    public Material material() { return material; }
    public String defaultName() { return defaultName; }
    public List<String> lore() { return lore; }

    public static ToolType byId(String id) {
        for (ToolType t : values()) if (t.id.equalsIgnoreCase(id)) return t;
        return null;
    }
}
