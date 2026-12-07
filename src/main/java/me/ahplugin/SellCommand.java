package me.ahplugin;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /sell */
public class SellCommand implements CommandExecutor {
    private final SellGuiListener gui;

    public SellCommand(SellGuiListener gui) {
        this.gui = gui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (sender instanceof Player p) gui.openSell(p);
        else sender.sendMessage("Players only.");
        return true;
    }
}
