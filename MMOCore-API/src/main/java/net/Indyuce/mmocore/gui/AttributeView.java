package net.Indyuce.mmocore.gui;

import io.lumine.mythic.lib.gui.Navigator;
import io.lumine.mythic.lib.gui.editable.EditableInventory;
import io.lumine.mythic.lib.gui.editable.GeneratedInventory;
import io.lumine.mythic.lib.gui.editable.item.InventoryItem;
import io.lumine.mythic.lib.gui.editable.item.PhysicalItem;
import io.lumine.mythic.lib.gui.editable.placeholder.Placeholders;
import io.lumine.mythic.lib.manager.StatManager;
import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.event.PlayerAttributeUseEvent;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.attribute.PlayerAttribute;
import net.Indyuce.mmocore.player.Message;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public class AttributeView extends EditableInventory {
    public AttributeView() {
        super("attribute-view");
    }

    @Override
    public @Nullable InventoryItem<?> resolveItem(@NotNull String function, @NotNull ConfigurationSection config) {
        if (function.equalsIgnoreCase("reallocation")) return new ReallocateButton(config);
        if (function.startsWith("attribute_")) return new AttributeItem(function, config);

        return null;
    }

    public AttrInventory newInventory(PlayerData data) {
        return new AttrInventory(data);
    }

    public class ReallocateButton extends PhysicalItem<AttrInventory> {
        public ReallocateButton(ConfigurationSection config) {
            super(config);
        }

        @Override
        public Placeholders getPlaceholders(AttrInventory inv, int n) {
            Placeholders holders = new Placeholders();
            holders.register("attribute_points", inv.playerData.getAttributePoints());
            holders.register("points", inv.playerData.getAttributeReallocationPoints());
            holders.register("total", inv.playerData.getAttributes().countPoints());
            return holders;
        }

        @Override
        public void onClick(@NotNull AttrInventory inv, @NotNull InventoryClickEvent event) {
            if (reallocate(inv.playerData)) inv.open();
        }
    }

    public static class AttributeItem extends PhysicalItem<AttrInventory> {
        @NotNull
        private final PlayerAttribute attribute;
        private final int shiftCost;

        public AttributeItem(String function, ConfigurationSection config) {
            super(config);

            var attributeId = function.substring("attribute_".length()).toLowerCase().replace(" ", "-").replace("_", "-");
            attribute = Objects.requireNonNull(MMOCore.plugin.attributeManager.get(attributeId), "Could not find attribute with ID '" + attributeId + "'");
            shiftCost = Math.max(config.getInt("shift-cost"), 1);
        }

        @Override
        public Placeholders getPlaceholders(AttrInventory inv, int n) {
            int total = inv.playerData.getAttributes().getInstance(attribute).getTotal();
            final var attrInst = inv.playerData.getAttributes().getInstance(attribute);

            Placeholders holders = new Placeholders();
            holders.register("name", attribute.getName());
            holders.register("buffs", attribute.getBuffs().size());
            holders.register("spent", attrInst.getBase());
            holders.register("total", attrInst.getTotal());
            holders.register("max", attribute.getMax());
            holders.register("current", total);
            holders.register("attribute_points", inv.playerData.getAttributePoints());
            holders.register("shift_points", shiftCost);
            attribute.getBuffs().forEach(buff -> {
                final String stat = buff.getTargetStat();
                var statBuffValue = buff.getCoefficient();
                holders.register("buff_" + buff.getTargetStat().toLowerCase(), StatManager.format(stat, statBuffValue));
                holders.register("total_" + buff.getTargetStat().toLowerCase(), StatManager.format(stat, statBuffValue * total));
            });

            return holders;
        }

        @Override
        public void onClick(@NotNull AttrInventory inv, @NotNull InventoryClickEvent event) {

            if (allocate(inv.playerData, attribute, shiftCost, event.getClick().isShiftClick())) inv.open();
        }
    }

    static boolean reallocate(PlayerData data) {
        int spent = data.getAttributes().countPoints();
        if (spent < 1) {
            Message.ATTRIBUTE_NO_POINTS_SPENT.send(data);
            return false;
        }

        if (data.getAttributeReallocationPoints() < 1) {
            Message.ATTRIBUTE_MISSING_REALLOCATION_POINT.send(data);
            return false;
        }

        data.getAttributes().getInstances().forEach(ins -> ins.setBase(0));
        data.giveAttributePoints(spent);
        data.giveAttributeReallocationPoints(-1);
        Message.ATTRIBUTE_POINTS_REALLOCATED.send(data, "points", data.getAttributePoints());
        return true;
    }

    static boolean allocate(PlayerData data, PlayerAttribute attribute, int shiftCost, boolean shiftClick) {
        if (data.getAttributePoints() < 1) {
            Message.ATTRIBUTE_MISSING_POINT.send(data);
            return false;
        }

        var ins = data.getAttributes().getInstance(attribute);
        if (attribute.hasMax() && ins.getBase() >= attribute.getMax()) {
            Message.ATTRIBUTE_MAX_POINTS_HIT.send(data);
            return false;
        }

        // Amount of points spent
        int pointsSpent = shiftClick ? shiftCost : 1;
        if (attribute.hasMax()) pointsSpent = Math.min(pointsSpent, attribute.getMax() - ins.getBase());

        if (shiftClick && data.getAttributePoints() < pointsSpent) {
            Message.ATTRIBUTE_MISSING_POINT_SHIFT.send(data, "shift_points", pointsSpent);
            return false;
        }

        ins.addBase(pointsSpent);
        data.giveAttributePoints(-pointsSpent);

        // Apply exp table as many times as required
        while (pointsSpent-- > 0)
            attribute.updateAdvancement(data, ins.getBase());

        Message.ATTRIBUTE_LEVEL_UP.send(data, "attribute", attribute.getName(), "level", ins.getBase());
        var calledEvent = new PlayerAttributeUseEvent(data, attribute);
        Bukkit.getServer().getPluginManager().callEvent(calledEvent);
        return true;
    }

    public class AttrInventory extends GeneratedInventory {
        private final PlayerData playerData;

        public AttrInventory(PlayerData playerData) {
            super(new Navigator(playerData.getMMOPlayerData()), AttributeView.this);

            this.playerData = playerData;
        }

        @Nullable ItemStack getAttributeIcon(PlayerAttribute attribute) {
            for (InventoryItem<?> item : getEditable().getItems()) {
                if (!(item instanceof AttributeItem)) continue;
                AttributeItem configured = (AttributeItem) item;
                if (configured.attribute == attribute) {
                    return configured.getDisplayedItem(this, 0);
                }
            }
            return null;
        }
    }
}