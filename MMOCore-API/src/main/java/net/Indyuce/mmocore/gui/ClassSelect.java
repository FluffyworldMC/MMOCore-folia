package net.Indyuce.mmocore.gui;

import io.lumine.mythic.lib.UtilityMethods;
import io.lumine.mythic.lib.gui.Navigator;
import io.lumine.mythic.lib.gui.editable.item.InventoryItem;
import io.lumine.mythic.lib.manager.StatManager;
import java.util.Locale;
import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.ClassOption;
import net.Indyuce.mmocore.api.player.profess.PlayerClass;
import net.Indyuce.mmocore.manager.InventoryManager;
import net.Indyuce.mmocore.player.Message;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ClassSelect extends AbstractClassSelect {
    private static final String[] STARTER_STATS = {
        "MAX_HEALTH", "MAX_MANA", "MAX_STAMINA", "ATTACK_DAMAGE", "ARMOR", "MOVEMENT_SPEED"
    };

    public ClassSelect() {
        super("class-select");
    }

    @Nullable
    @Override
    public InventoryItem<?> resolveItem(@NotNull String function, @NotNull ConfigurationSection config) {
        if (function.startsWith("class")) return new ClassItem(config);
        return null;
    }

    public ProfessSelectionInventory newInventory(PlayerData data) {
        return newInventory(data, null);
    }

    public ProfessSelectionInventory newInventory(PlayerData data, @Nullable Runnable profileRunnable) {
        return new ProfessSelectionInventory(data, profileRunnable);
    }

    public class ClassItem extends AbstractClassItem<ProfessSelectionInventory> {
        public ClassItem(ConfigurationSection config) {
            super(config, "class-".length());
        }

        @Override
        public io.lumine.mythic.lib.gui.editable.placeholder.Placeholders getPlaceholders(ProfessSelectionInventory inv, int n) {
            var placeholders = super.getPlaceholders(inv, n);
            for (String stat : STARTER_STATS) {
                placeholders.register("start_" + stat.toLowerCase(Locale.ROOT),
                    StatManager.format(stat, playerClass.calculateBaseStat(stat, 1, inv.playerData)));
            }
            return placeholders;
        }

        @Override
        public void onClick(@NotNull ProfessSelectionInventory inv, @NotNull InventoryClickEvent event) {

            if (!canChoose(inv.playerData, playerClass, inv.profileCallback != null)) return;

            inv.getNavigator().unblockClosing();
            final PlayerClass playerClass = findDeepestSubclass(inv.playerData, this.playerClass);
            InventoryManager.CLASS_CONFIRM.get(UtilityMethods.kebabCase(playerClass.getId())).newInventory(inv, inv.profileCallback != null).open();
        }
    }

    static boolean canChoose(PlayerData data, PlayerClass playerClass, boolean initialProfile) {
        if ("HUMAN".equalsIgnoreCase(playerClass.getId())) return false;
        if (!initialProfile && data.getClassPoints() < 1) {
            Message.CANT_CHOOSE_NEW_CLASS.send(data);
            return false;
        }

        if (playerClass.hasOption(ClassOption.NEEDS_PERMISSION) && !data.getPlayer().hasPermission("mmocore.class." + playerClass.getId().toLowerCase())) {
            Message.NO_PERMISSION_FOR_CLASS.send(data);
            return false;
        }

        if (playerClass.equals(data.getProfess())) {
            Message.ALREADY_ON_CLASS.send(data, "class", playerClass.getName());
            return false;
        }
        return true;
    }

    public class ProfessSelectionInventory extends AbstractClassGeneratedInventory {
        public ProfessSelectionInventory(PlayerData playerData, @Nullable Runnable profileRunnable) {
            super(new Navigator(playerData.getMMOPlayerData()), playerData, profileRunnable);
        }
    }

    /**
     * When switching from a class where you had progress before,
     * you should be instantly redirected to the highest subclass
     * in the subclass tree that you chose, because your progress
     * is saved there.
     * <p>
     * It's also more RPG style to take the player back to the subclass
     * he chose because that way he can't turn back and chose another path.
     * <p>
     * This does NOT function properly with subclass nets yet.
     *
     * @param root The root class, it's called the root because since the
     *             player was able to choose it in the class GUI, it should
     *             be at the bottom of the class tree.
     */
    static PlayerClass findDeepestSubclass(PlayerData player, PlayerClass root) {
        for (String checkedName : player.getSavedClasses()) {
            PlayerClass checked = MMOCore.plugin.classManager.getOrThrow(checkedName);
            if (root.hasSubclass(checked))
                return checked;
        }

        return root;
    }
}
