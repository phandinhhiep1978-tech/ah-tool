package me.ahplugin;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

import static me.ahplugin.AuctionManager.line;

/** /stats [player] (name + money) and /selltop (leaderboard by name). */
public class StatsCommand implements TabExecutor {
    private final Economy econ;
    private final SellData data;

    public StatsCommand(Economy econ, SellData data) {
        this.econ = econ;
        this.data = data;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("selltop")) {
            top(sender);
            return true;
        }
        OfflinePlayer target;
        if (args.length > 0) {
            target = Bukkit.getOfflinePlayerIfCached(args[0]);
            if (target == null) {
                sender.sendMessage(line("&cKhông tìm thấy người chơi: &f" + args[0]));
                return true;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            sender.sendMessage("Dùng: /stats <người chơi>");
            return true;
        }

        SellData.Stat st = data.stat(target.getUniqueId());
        sender.sendMessage(line("&6&l===== THỐNG KÊ ====="));
        sender.sendMessage(line("&7Tên: &f" + (target.getName() != null ? target.getName() : "?")));
        sender.sendMessage(line("&7Số dư: &a$" + NumberUtil.format(econ.getBalance(target))));
        sender.sendMessage(line("&7Tổng tiền đã bán (/sell): &a$" + NumberUtil.format(st == null ? 0 : st.earned)));
        sender.sendMessage(line("&7Số vật phẩm đã bán: &f" + (st == null ? 0 : st.items)));
        sender.sendMessage(line("&7Số lần bán: &f" + (st == null ? 0 : st.sales)));
        return true;
    }

    private void top(CommandSender sender) {
        List<SellData.Stat> top = data.top(10);
        sender.sendMessage(line("&6&l===== TOP BÁN HÀNG (/sell) ====="));
        if (top.isEmpty()) {
            sender.sendMessage(line("&7Chưa có ai bán vật phẩm."));
            return;
        }
        for (int i = 0; i < top.size(); i++) {
            SellData.Stat s = top.get(i);
            sender.sendMessage(line("&e#" + (i + 1) + " &f" + s.name + " &7- &a$" + NumberUtil.format(s.earned)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!cmd.getName().equalsIgnoreCase("stats") || args.length != 1) return List.of();
        String typed = args[0].toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
