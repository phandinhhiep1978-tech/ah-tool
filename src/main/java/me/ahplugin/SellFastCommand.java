package me.ahplugin;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import static me.ahplugin.AuctionManager.line;

/** /sellfast <amount|off>: sales up to this total skip the confirmation GUI. */
public class SellFastCommand implements CommandExecutor {
    private final SellData data;

    public SellFastCommand(SellData data) {
        this.data = data;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        if (args.length != 1) {
            double now = data.getSellFast(p.getUniqueId());
            p.sendMessage(line("&eSellFast hiện tại: " + (now > 0 ? "&a$" + NumberUtil.format(now) : "&cTẮT")
                    + " &7(Dùng: /sellfast <số tiền|off>)"));
            return true;
        }
        double limit = args[0].equalsIgnoreCase("off") ? 0 : NumberUtil.parse(args[0]);
        if (limit < 0) {
            p.sendMessage(line("&cSố tiền không hợp lệ. Ví dụ: /sellfast 500k, /sellfast 100m, /sellfast 1b, /sellfast off"));
            return true;
        }
        data.setSellFast(p.getUniqueId(), limit);
        p.sendMessage(line(limit > 0
                ? "&aĐã đặt giới hạn bán nhanh (/sellfast) là: &e$" + NumberUtil.format(limit)
                : "&eĐã &cTẮT &ebán nhanh (/sellfast). Mọi lần bán đều cần xác nhận."));
        return true;
    }
}
