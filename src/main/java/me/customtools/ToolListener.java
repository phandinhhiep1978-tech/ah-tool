package me.customtools;

import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.TileState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

public class ToolListener implements Listener {
    private static final int MAX_TREE_BLOCKS = 250;   // logs + leaves per tree
    private static final int LEAF_DEPTH = 6;          // vanilla leaf distance is at most 7
    private static final int DURABILITY_RESERVE = 2;  // AOE stops here so vanilla's own hit can still land

    private static final BlockFace[] FACES = {
            BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private static final Set<Material> NEVER_BREAK = EnumSet.of(
            Material.BEDROCK, Material.BARRIER, Material.END_PORTAL_FRAME, Material.END_PORTAL,
            Material.END_GATEWAY, Material.NETHER_PORTAL, Material.COMMAND_BLOCK,
            Material.CHAIN_COMMAND_BLOCK, Material.REPEATING_COMMAND_BLOCK, Material.STRUCTURE_BLOCK,
            Material.JIGSAW, Material.REINFORCED_DEEPSLATE, Material.LIGHT);

    private static final Set<Material> CROPS = EnumSet.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART);

    private static final Set<Material> TILLABLE = EnumSet.of(
            Material.DIRT, Material.GRASS_BLOCK, Material.DIRT_PATH, Material.COARSE_DIRT);

    private final RecipeManager recipes;
    /** Players whose AOE is running: our synthetic events must not trigger AOE again (no recursion). */
    private final Set<UUID> busy = new HashSet<>();

    public ToolListener(RecipeManager recipes) {
        this.recipes = recipes;
    }

    // ------------------------------------------------------------------ crafting

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(recipes.keys());
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        ToolType type = recipes.typeOf(e.getRecipe());
        if (type == null) return;
        ItemStack[] grid = e.getInventory().getMatrix();
        if (grid.length < 9) return;
        // Index 4 = center slot (slot 5). null result = blocked (sword at Sharpness X, or tool already custom).
        e.getInventory().setResult(ToolItems.buildCraftResult(type, grid[4]));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        ToolType type = recipes.typeOf(e.getRecipe());
        if (type == null) return;
        // Last line of defence: never hand out an untagged result.
        if (ToolItems.getType(e.getInventory().getResult()) != type) e.setCancelled(true);
    }

    // ------------------------------------------------------------------ breaking (axe / pickaxe / shovel / hoe crops)

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (busy.contains(p.getUniqueId())) return;

        ItemStack tool = p.getInventory().getItemInMainHand();
        ToolType type = ToolItems.getType(tool);
        if (type == null) return;

        Block origin = e.getBlock();
        List<Block> targets = switch (type) {
            case AXE -> axeTargets(p, origin);
            case PICKAXE -> pickaxeTargets(p, origin);
            case SHOVEL -> shovelTargets(p, origin);
            case HOE -> hoeTargets(p, origin);
            default -> List.of();
        };
        if (targets.isEmpty()) return;

        busy.add(p.getUniqueId());
        try {
            for (Block b : targets) {
                if (b.getType().isAir()) continue;

                // Ask protection plugins (WorldGuard, claims...) about every single block.
                BlockBreakEvent probe = new BlockBreakEvent(b, p);
                Bukkit.getPluginManager().callEvent(probe);
                if (probe.isCancelled()) continue;

                int cost = type == ToolType.AXE && isLeaf(b.getType()) ? 0 : 1; // leaves are free for the axe
                if (cost > 0 && !damageTool(p, tool, cost)) break;

                if (p.getGameMode() == GameMode.CREATIVE || !probe.isDropItems()) {
                    b.setType(Material.AIR);
                } else {
                    b.breakNaturally(tool); // applies Fortune / Silk Touch from the tool
                }
            }
        } finally {
            busy.remove(p.getUniqueId());
        }
    }

    // ------------------------------------------------------------------ hoe tilling

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        if (p.isSneaking() || busy.contains(p.getUniqueId())) return;

        ItemStack tool = p.getInventory().getItemInMainHand();
        if (ToolItems.getType(tool) != ToolType.HOE) return;

        Block origin = e.getClickedBlock();
        if (origin == null || !TILLABLE.contains(origin.getType())) return;

        busy.add(p.getUniqueId());
        try {
            // The clicked block itself is tilled by vanilla; we do the other 8.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    Block b = origin.getRelative(dx, 0, dz);
                    if (!loaded(b) || !TILLABLE.contains(b.getType())
                            || !b.getRelative(BlockFace.UP).getType().isAir()) continue;

                    PlayerInteractEvent probe = new PlayerInteractEvent(
                            p, Action.RIGHT_CLICK_BLOCK, tool, b, e.getBlockFace(), EquipmentSlot.HAND);
                    Bukkit.getPluginManager().callEvent(probe);
                    if (probe.useInteractedBlock() == Event.Result.DENY) continue;

                    if (!damageTool(p, tool, 1)) return;
                    b.setType(b.getType() == Material.COARSE_DIRT ? Material.DIRT : Material.FARMLAND);
                    b.getWorld().playSound(b.getLocation().add(0.5, 0.5, 0.5),
                            Sound.ITEM_HOE_TILL, SoundCategory.BLOCKS, 1f, 1f);
                }
            }
        } finally {
            busy.remove(p.getUniqueId());
        }
    }

    // ------------------------------------------------------------------ target selection

    private List<Block> axeTargets(Player p, Block origin) {
        if (p.isSneaking() || !isLog(origin.getType())) return List.of();

        // 1) BFS over connected logs of the same wood family (26 neighbours: trees grow diagonally).
        String family = family(origin.getType());
        Set<Block> logs = new LinkedHashSet<>();
        Deque<Block> queue = new ArrayDeque<>();
        logs.add(origin);
        queue.add(origin);
        search:
        while (!queue.isEmpty()) {
            Block c = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (logs.size() >= MAX_TREE_BLOCKS) break search;
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        Block n = c.getRelative(dx, dy, dz);
                        if (!loaded(n) || logs.contains(n)) continue;
                        Material m = n.getType();
                        if (isLog(m) && family(m).equals(family)) {
                            logs.add(n);
                            queue.add(n);
                        }
                    }
                }
            }
        }

        // 2) Leaves: spread from the logs through leaf blocks, at most LEAF_DEPTH steps.
        Set<Block> leaves = new LinkedHashSet<>();
        List<Block> frontier = new ArrayList<>(logs);
        leafSearch:
        for (int depth = 1; depth <= LEAF_DEPTH && !frontier.isEmpty(); depth++) {
            List<Block> next = new ArrayList<>();
            for (Block b : frontier) {
                for (BlockFace f : FACES) {
                    if (logs.size() + leaves.size() >= MAX_TREE_BLOCKS) break leafSearch;
                    Block n = b.getRelative(f);
                    if (!loaded(n) || leaves.contains(n) || !isTreeLeaf(n, depth)) continue;
                    leaves.add(n);
                    next.add(n);
                }
            }
            frontier = next;
        }

        // A log structure with no natural leaves is a build, not a tree: only break the one block.
        if (leaves.isEmpty()) return List.of();

        List<Block> out = new ArrayList<>(logs);
        out.remove(origin); // vanilla breaks the origin itself
        out.addAll(leaves);
        return out;
    }

    private List<Block> pickaxeTargets(Player p, Block origin) {
        if (!canBreak(origin, Tag.MINEABLE_PICKAXE)) return List.of();
        BlockFace face = resolveFace(p, origin);
        boolean downward = face == BlockFace.UP || face == BlockFace.DOWN || p.getLocation().getPitch() > 45;

        Axis normal;
        if (p.isSneaking()) {
            if (!downward) return List.of();  // Shift + horizontal = 1x1 precision
            normal = Axis.Y;                  // Shift + down = 3x3 horizontal layer (X/Z)
        } else {
            normal = axisOf(face);            // 3x3 perpendicular to the hit face
        }
        return plane(origin, normal, b -> canBreak(b, Tag.MINEABLE_PICKAXE));
    }

    private List<Block> shovelTargets(Player p, Block origin) {
        if (p.isSneaking() || !canBreak(origin, Tag.MINEABLE_SHOVEL)) return List.of();
        return plane(origin, axisOf(resolveFace(p, origin)), b -> canBreak(b, Tag.MINEABLE_SHOVEL));
    }

    private List<Block> hoeTargets(Player p, Block origin) {
        if (p.isSneaking() || !CROPS.contains(origin.getType())) return List.of();
        List<Block> out = new ArrayList<>(8);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                Block b = origin.getRelative(dx, 0, dz);
                if (loaded(b) && CROPS.contains(b.getType())
                        && b.getBlockData() instanceof Ageable a && a.getAge() >= a.getMaximumAge()) {
                    out.add(b);
                }
            }
        }
        return out;
    }

    /** The 8 blocks around {@code o} in the plane whose normal is {@code normal}. */
    private List<Block> plane(Block o, Axis normal, Predicate<Block> ok) {
        List<Block> out = new ArrayList<>(8);
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                int dx = 0, dy = 0, dz = 0;
                switch (normal) {
                    case Y -> { dx = a; dz = b; }
                    case Z -> { dx = a; dy = b; }
                    case X -> { dz = a; dy = b; }
                }
                Block n = o.getRelative(dx, dy, dz);
                if (loaded(n) && ok.test(n)) out.add(n);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static Axis axisOf(BlockFace f) {
        return switch (f) {
            case UP, DOWN -> Axis.Y;
            case NORTH, SOUTH -> Axis.Z;
            default -> Axis.X;
        };
    }

    /** Face of {@code origin} the player is hitting (ray trace), with a look-direction fallback. */
    private static BlockFace resolveFace(Player p, Block origin) {
        RayTraceResult r = p.rayTraceBlocks(7.0, FluidCollisionMode.NEVER);
        if (r != null && origin.equals(r.getHitBlock()) && r.getHitBlockFace() != null) return r.getHitBlockFace();

        Vector d = p.getEyeLocation().getDirection();
        double ax = Math.abs(d.getX()), ay = Math.abs(d.getY()), az = Math.abs(d.getZ());
        if (ay >= ax && ay >= az) return d.getY() > 0 ? BlockFace.DOWN : BlockFace.UP;
        if (ax >= az) return d.getX() > 0 ? BlockFace.WEST : BlockFace.EAST;
        return d.getZ() > 0 ? BlockFace.NORTH : BlockFace.SOUTH;
    }

    private static boolean canBreak(Block b, Tag<Material> toolTag) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || NEVER_BREAK.contains(m) || m.getHardness() < 0 || !toolTag.isTagged(m)) {
            return false;
        }
        return !(b.getState(false) instanceof TileState); // chests, furnaces, spawners... stay untouched
    }

    private static boolean loaded(Block b) {
        return b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4);
    }

    private static boolean isLog(Material m) {
        return Tag.LOGS.isTagged(m); // *_LOG, *_STEM, *_HYPHAE, *_WOOD (+ stripped)
    }

    private static boolean isLeaf(Material m) {
        return Tag.LEAVES.isTagged(m) || m == Material.NETHER_WART_BLOCK
                || m == Material.WARPED_WART_BLOCK || m == Material.SHROOMLIGHT;
    }

    /** OAK_LOG / STRIPPED_OAK_WOOD -> OAK; CRIMSON_STEM / CRIMSON_HYPHAE -> CRIMSON. */
    private static String family(Material m) {
        String n = m.name().replace("STRIPPED_", "");
        for (String s : new String[]{"_LOG", "_WOOD", "_STEM", "_HYPHAE"}) {
            if (n.endsWith(s)) return n.substring(0, n.length() - s.length());
        }
        return n;
    }

    /** Natural (non-player-placed) leaf that belongs to this tree: its decay distance equals our BFS depth. */
    private static boolean isTreeLeaf(Block b, int depth) {
        if (!isLeaf(b.getType())) return false;
        BlockData d = b.getBlockData();
        return !(d instanceof Leaves l) || (!l.isPersistent() && l.getDistance() == depth);
    }

    /**
     * Applies {@code amount} durability (Unbreaking aware). Returns false if the tool is nearly broken
     * so the caller stops; the tool is never destroyed by AOE.
     */
    private static boolean damageTool(Player p, ItemStack tool, int amount) {
        if (p.getGameMode() == GameMode.CREATIVE) return true;
        ItemMeta meta = tool.getItemMeta();
        if (!(meta instanceof Damageable dmg) || meta.isUnbreakable()) return true;

        int unbreaking = tool.getEnchantmentLevel(ToolItems.unbreaking());
        int damage = 0;
        for (int i = 0; i < amount; i++) {
            if (unbreaking == 0 || ThreadLocalRandom.current().nextInt(unbreaking + 1) == 0) damage++;
        }
        if (dmg.getDamage() + damage >= tool.getType().getMaxDurability() - DURABILITY_RESERVE) return false;

        dmg.setDamage(dmg.getDamage() + damage);
        tool.setItemMeta(meta);
        return true;
    }
}
