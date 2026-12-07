package me.customtools;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Registers the 5 shaped recipes. The center tool matches by material only; meta is handled in ToolListener. */
public class RecipeManager {
    private final Plugin plugin;
    private final Map<NamespacedKey, ToolType> recipes = new LinkedHashMap<>();

    public RecipeManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        add(ToolType.SWORD, new String[]{"III", "IXI", "III"});
        add(ToolType.AXE, new String[]{"SSS", "SXS", "GIG"});
        add(ToolType.PICKAXE, new String[]{"SSS", "IXI", "ITI"});
        add(ToolType.SHOVEL, new String[]{"SSS", "SXS", "GTG"});
        add(ToolType.HOE, new String[]{"SSS", "GXG", "GGG"});
    }

    private void add(ToolType type, String[] shape) {
        NamespacedKey key = NamespacedKey.fromString("customtools:custom_netherite_" + type.id());
        Bukkit.removeRecipe(key); // safe on reload
        ShapedRecipe r = new ShapedRecipe(key, ToolItems.create(type));
        r.shape(shape);
        String all = String.join("", shape);
        // Paper rejects ingredients whose symbol is not in the shape, so only set the ones used.
        if (all.indexOf('I') >= 0) r.setIngredient('I', Material.NETHERITE_INGOT);
        if (all.indexOf('S') >= 0) r.setIngredient('S', Material.NETHERITE_SCRAP);
        if (all.indexOf('G') >= 0) r.setIngredient('G', Material.GOLD_INGOT);
        if (all.indexOf('T') >= 0) r.setIngredient('T', Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        // Any netherite tool of that type (enchanted/damaged/renamed) is accepted in the center.
        r.setIngredient('X', new RecipeChoice.MaterialChoice(type.material()));
        if (!Bukkit.addRecipe(r)) { // the server refused it: say so in the log instead of failing silently
            plugin.getLogger().warning("Recipe was rejected by the server: " + key);
            return;
        }
        recipes.put(key, type);
    }

    public void unregister() {
        recipes.keySet().forEach(Bukkit::removeRecipe);
        recipes.clear();
    }

    /** The custom type this recipe produces, or null if it is not one of ours. */
    public ToolType typeOf(Recipe recipe) {
        return recipe instanceof Keyed k ? recipes.get(k.getKey()) : null;
    }

    public Collection<NamespacedKey> keys() {
        return recipes.keySet();
    }
}
