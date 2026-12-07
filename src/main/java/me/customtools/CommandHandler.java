package me.customtools;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;
import java.util.List;

/** /customtools give <player> <sword|axe|pickaxe|shovel|hoe> */
public class CommandHandler implements TabExecutor {
    private static final String PERM = "customtools.admin";

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(ToolItems.line("&cYou don't have permission."));
            return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("give")) {
            sender.sendMessage(ToolItems.line("&cUsage: /" + label + " give <player> <sword|axe|pickaxe|shovel|hoe>"));
            return true;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ToolItems.line("&cPlayer not found: " + args[1]));
            return true;
        }
        ToolType type = ToolType.byId(args[2]);
        if (type == null) {
            sender.sendMessage(ToolItems.line("&cUnknown tool. Use: sword, axe, pickaxe, shovel, hoe"));
            return true;
        }
        ItemStack item = ToolItems.create(type);
        target.getInventory().addItem(item).values()
                .forEach(left -> target.getWorld().dropItem(target.getLocation(), left));
        sender.sendMessage(ToolItems.line("&aGave &e" + type.id() + " &ato &e" + target.getName()));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission(PERM)) return List.of();
        String last = args[args.length - 1].toLowerCase();
        List<String> options = switch (args.length) {
            case 1 -> List.of("give");
            case 2 -> Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
            case 3 -> Arrays.stream(ToolType.values()).map(ToolType::id).toList();
            default -> List.of();
        };
        return options.stream().filter(s -> s.toLowerCase().startsWith(last)).toList();
    }
}
