package dev.bermudasheart;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public final class BermudasHeartPlugin extends JavaPlugin implements TabExecutor {

    private MaceItem maceItem;
    private TrueTriangle trueTriangle;
    private boolean internalDamage;
    private NamespacedKey recipeKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        maceItem = new MaceItem(this);
        recipeKey = new NamespacedKey(this, "bermudas_heart");

        MaceListener listener = new MaceListener(this, maceItem);
        getServer().getPluginManager().registerEvents(listener, this);

        trueTriangle = new TrueTriangle(this, maceItem);
        trueTriangle.enable();
        getServer().getPluginManager().registerEvents(trueTriangle, this);

        PluginCommand command = getCommand("bermudasheart");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }

        if (getConfig().getBoolean("recipe.enabled", true)) registerRecipe();
        getLogger().info("The tide rises. Bermuda's Heart is ready.");
    }

    @Override
    public void onDisable() {
        if (trueTriangle != null) trueTriangle.disable();
        Bukkit.removeRecipe(recipeKey);
    }

    /** True while the plugin itself is dealing damage (shockwave, domain water), so it isn't counted as a hit. */
    public TrueTriangle getTrueTriangle() {
        return trueTriangle;
    }

    public boolean isInternalDamage() {
        return internalDamage;
    }

    public void dealInternalDamage(LivingEntity target, double amount, Entity source) {
        internalDamage = true;
        try {
            if (source != null) target.damage(amount, source);
            else target.damage(amount);
        } finally {
            internalDamage = false;
        }
    }

    /*
     *   P H P      P = Prismarine Shard   H = Heart of the Sea
     *   N C N      N = Nautilus Shell     C = Heavy Core
     *     B        B = Breeze Rod
     */
    private void registerRecipe() {
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, maceItem.create());
        recipe.shape("PHP", "NCN", " B ");
        recipe.setIngredient('P', Material.PRISMARINE_SHARD);
        recipe.setIngredient('H', Material.HEART_OF_THE_SEA);
        recipe.setIngredient('N', Material.NAUTILUS_SHELL);
        recipe.setIngredient('C', Material.HEAVY_CORE);
        recipe.setIngredient('B', Material.BREEZE_ROD);
        Bukkit.addRecipe(recipe);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("Usage: /" + label + " <give|reload> [player]", NamedTextColor.RED));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "give" -> {
                Player target;
                if (args.length >= 2) {
                    target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) {
                        sender.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
                        return true;
                    }
                } else if (sender instanceof Player self) {
                    target = self;
                } else {
                    sender.sendMessage(Component.text("Console must name a player.", NamedTextColor.RED));
                    return true;
                }
                target.getInventory().addItem(maceItem.create())
                        .values().forEach(left -> target.getWorld().dropItem(target.getLocation(), left));
                target.sendMessage(Component.text("The ocean answers. You hold Bermuda's Heart.", NamedTextColor.AQUA));
                if (target != sender) {
                    sender.sendMessage(Component.text("Gave Bermuda's Heart to " + target.getName(), NamedTextColor.AQUA));
                }
            }
            case "reload" -> {
                reloadConfig();
                Bukkit.removeRecipe(recipeKey);
                if (getConfig().getBoolean("recipe.enabled", true)) registerRecipe();
                sender.sendMessage(Component.text("Bermuda's Heart config reloaded.", NamedTextColor.AQUA));
            }
            default -> sender.sendMessage(Component.text("Usage: /" + label + " <give|reload> [player]", NamedTextColor.RED));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("give", "reload")) if (s.startsWith(args[0].toLowerCase())) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[1].toLowerCase())) out.add(p.getName());
            }
        }
        return out;
    }
}
