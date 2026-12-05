package dev.bermudasheart;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Creates and recognises the Bermuda's Heart item. */
public final class MaceItem {

    /** Points at assets/bermudas_heart/items/bermudas_heart.json in the resource pack. */
    public static final NamespacedKey MODEL = new NamespacedKey("bermudas_heart", "bermudas_heart");

    private static final TextColor ABYSS = TextColor.color(0x3FD0FF);
    private static final TextColor FOAM = TextColor.color(0x7FE6D8);

    private final NamespacedKey tagKey;

    public MaceItem(BermudasHeartPlugin plugin) {
        this.tagKey = new NamespacedKey(plugin, "bermudas_heart");
    }

    public ItemStack create() {
        ItemStack item = new ItemStack(Material.MACE);
        ItemMeta meta = item.getItemMeta();

        meta.displayName(Component.text("Bermuda's Heart", ABYSS)
                .decoration(TextDecoration.ITALIC, false)
                .decorate(TextDecoration.BOLD));
        meta.lore(List.of(
                line("Forged where ships vanish and", NamedTextColor.GRAY, true),
                line("the sea forgets its own depth.", NamedTextColor.GRAY, true),
                Component.empty(),
                line("Right-click: Tidal Shockwave", FOAM, false),
                line("Sneak + right-click: Tidal Dash", FOAM, false),
                line("5 hits in a row: The True Triangle", FOAM, false),
                line("While raining: +15% damage", FOAM, false)
        ));
        meta.setRarity(ItemRarity.EPIC);
        meta.setItemModel(MODEL);
        meta.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);

        item.setItemMeta(meta);
        return item;
    }

    public boolean isMace(ItemStack item) {
        if (item == null || item.getType() != Material.MACE || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(tagKey, PersistentDataType.BYTE);
    }

    private static Component line(String text, TextColor color, boolean italic) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, italic);
    }
}
