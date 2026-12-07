package me.ahplugin;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import me.customtools.RecipeManager;
import me.customtools.ToolItems;
import me.customtools.ToolListener;

public class Main extends JavaPlugin {
    private AuctionManager auctions;
    private SellData sellData;
    private SellGuiListener sellGui;
    private RecipeManager recipes;
    private boolean modSpawn;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        modSpawn = getConfig().getBoolean("modspawn", true);

        // CustomTools part: needs no economy, so it starts first and never depends on the /ah part.
        ToolItems.init();
        recipes = new RecipeManager(this);
        recipes.register();
        getLogger().info(recipes.keys().size() + "/5 custom tool recipes registered.");
        getServer().getPluginManager().registerEvents(new ToolListener(recipes), this);
        me.customtools.CommandHandler tools = new me.customtools.CommandHandler();
        setup("customtools", tools, tools);

        // The economy plugin (EssentialsX, CMI...) may register after us, so hook up on the next tick.
        getServer().getScheduler().runTask(this, this::init);
    }

    private void init() {
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            getLogger().severe("No economy plugin found (install EssentialsX next to Vault). /ah and /sell are off; custom tools still work.");
            return;
        }
        auctions = new AuctionManager(this, rsp.getProvider());
        auctions.load();

        GuiListener gui = new GuiListener(this, auctions);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(new SpawnListener(this), this);

        CommandHandler handler = new CommandHandler(this, auctions, gui);
        for (String name : new String[]{"ah", "fastbuy", "modspawn"}) {
            PluginCommand c = getCommand(name);
            if (c != null) {
                c.setExecutor(handler);
                c.setTabCompleter(handler);
            }
        }
        getServer().getScheduler().runTaskTimer(this, auctions::sweep, 1200L, 1200L);

        // /sell module: shares the /ah prices and the same economy.
        sellData = new SellData(this);
        sellData.load();
        sellGui = new SellGuiListener(this, auctions.economy(), new PriceManager(this, auctions), sellData);
        getServer().getPluginManager().registerEvents(sellGui, this);
        StatsCommand stats = new StatsCommand(auctions.economy(), sellData);
        setup("sell", new SellCommand(sellGui), null);
        setup("sellfast", new SellFastCommand(sellData), null);
        setup("stats", stats, stats);
        setup("selltop", stats, stats);

        if (getConfig().getBoolean("stats.sidebar", true)) {
            StatsBoard board = new StatsBoard(this, auctions.economy());
            getServer().getPluginManager().registerEvents(board, this);
            getServer().getScheduler().runTaskTimer(this, board::tick, 1L, 20L);
        }
    }

    private void setup(String name, CommandExecutor executor, TabCompleter completer) {
        PluginCommand c = getCommand(name);
        if (c == null) return;
        c.setExecutor(executor);
        if (completer != null) c.setTabCompleter(completer);
    }

    @Override
    public void onDisable() {
        if (recipes != null) recipes.unregister();
        if (sellGui != null) sellGui.shutdown(); // hands every pending /sell item back first
        if (sellData != null) sellData.save(true);
        if (auctions != null) auctions.save(true);
    }

    public boolean isModSpawn() {
        return modSpawn;
    }

    public void setModSpawn(boolean on) {
        modSpawn = on;
        getConfig().set("modspawn", on);
        saveConfig();
    }
}
