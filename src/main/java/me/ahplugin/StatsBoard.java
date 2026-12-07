package me.ahplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sidebar like the screenshot: the player's name on top, "$ 25B" under it, refreshed every second.
 * shortcut: it gives each player their own scoreboard, so another scoreboard plugin would fight over it;
 * turn it off with stats.sidebar: false in config.yml.
 */
public class StatsBoard implements Listener {
    private static final class Board {
        final Scoreboard sb;
        final Objective obj;
        String entry;

        Board(Scoreboard sb, Objective obj) {
            this.sb = sb;
            this.obj = obj;
        }
    }

    private final Main plugin;
    private final Economy econ;
    private final Map<UUID, Board> boards = new HashMap<>();

    public StatsBoard(Main plugin, Economy econ) {
        this.plugin = plugin;
        this.econ = econ;
    }

    /** Called once per second, and when the plugin starts for players who are already online. */
    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) update(p);
    }

    private void update(Player p) {
        Board b = boards.computeIfAbsent(p.getUniqueId(), id -> create(p));
        if (p.getScoreboard() != b.sb) p.setScoreboard(b.sb); // something else replaced it
        String entry = "§a$ §f" + NumberUtil.format(econ.getBalance(p));
        if (entry.equals(b.entry)) return;
        if (b.entry != null) b.sb.resetScores(b.entry);
        b.entry = entry;
        b.obj.getScore(entry).setScore(1);
    }

    private Board create(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = sb.registerNewObjective("ahstats", Criteria.DUMMY, Component.text(p.getName(), NamedTextColor.WHITE));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        hideNumbers(obj);
        return new Board(sb, obj);
    }

    /** Removes the red score number on the right. Paper API 1.20.4+; older servers simply keep the number. */
    private void hideNumbers(Objective obj) {
        try {
            Class<?> format = Class.forName("io.papermc.paper.scoreboard.numbers.NumberFormat");
            Object blank = format.getMethod("blank").invoke(null);
            Objective.class.getMethod("numberFormat", format).invoke(obj, blank);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // number stays visible
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTask(plugin, () -> { if (e.getPlayer().isOnline()) update(e.getPlayer()); });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        boards.remove(e.getPlayer().getUniqueId());
    }
}
