package net.Indyuce.mmocore.gui;

import ai.resourcepack.dialogs.api.ClickContext;
import ai.resourcepack.dialogs.api.DialogContainer;
import ai.resourcepack.dialogs.api.DialogEngine;
import ai.resourcepack.dialogs.api.DialogEngineAPI;
import ai.resourcepack.dialogs.api.event.DialogCloseEvent;
import ai.resourcepack.dialogs.api.event.DialogOpenEvent;
import io.lumine.mythic.lib.manager.StatManager;
import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.ClassOption;
import net.Indyuce.mmocore.api.player.profess.PlayerClass;
import net.Indyuce.mmocore.manager.InventoryManager;
import net.Indyuce.mmocore.skill.ClassSkill;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class StudioMMOMenus implements Listener {
    public enum View {
        CLASSES("main", "mmocore.class-select"),
        ATTRIBUTES("page_2", "mmocore.attributes"),
        STATS("page_3", "mmocore.profile");

        private final String page;
        private final String permission;

        View(String page, String permission) {
            this.page = page;
            this.permission = permission;
        }
    }

    private static final class Stat {
        final String id;

        Stat(String id) {
            this.id = id;
        }

        String key() { return id.toLowerCase(Locale.ROOT); }
    }

    private static final class Attribute {
        final String id;
        final Material icon;

        Attribute(String id, Material icon) {
            this.id = id;
            this.icon = icon;
        }
    }

    private static final String ID = "menu2:mmocore";
    private static final String TICKET = "_mc_ticket";
    private static final List<String> CLASSES = List.of("WARRIOR", "ASSASSIN", "ARCHER", "MAGE", "GUARDIAN");
    private static final int SKILL_PREVIEW_SLOTS = 6;
    private static final List<Attribute> ATTRIBUTES = List.of(
        new Attribute("damage", Material.IRON_SWORD),
        new Attribute("protection", Material.SHIELD),
        new Attribute("health", Material.GOLDEN_APPLE),
        new Attribute("mana", Material.LAPIS_LAZULI),
        new Attribute("critical-chance", Material.SPECTRAL_ARROW),
        new Attribute("critical-damage", Material.NETHERITE_SWORD),
        new Attribute("speed", Material.SUGAR),
        new Attribute("additional", Material.EXPERIENCE_BOTTLE));
    private static final List<Stat> STATS = List.of(
        new Stat("MAX_HEALTH"), new Stat("MAX_MANA"),
        new Stat("ATTACK_DAMAGE"), new Stat("DEFENSE"),
        new Stat("MOVEMENT_SPEED"), new Stat("ATTACK_SPEED"),
        new Stat("CRITICAL_STRIKE_CHANCE"), new Stat("CRITICAL_STRIKE_POWER"),
        new Stat("SKILL_DAMAGE"),
        new Stat("COOLDOWN_REDUCTION"), new Stat("ADDITIONAL_EXPERIENCE"));
    private static final int STARTER_STATS = 4;

    private static volatile StudioMMOMenus active;
    private final MMOCore plugin;
    private final DialogEngineAPI dialogs;
    private final Map<UUID, Screen> screens = new ConcurrentHashMap<>();

    private StudioMMOMenus(MMOCore plugin) {
        this.plugin = plugin;
        this.dialogs = DialogEngine.api();
    }

    public static void initialize(MMOCore plugin) {
        if (!Bukkit.getPluginManager().isPluginEnabled("DialogEngine")) return;
        StudioMMOMenus menus = null;
        try {
            menus = new StudioMMOMenus(plugin);
            for (Attribute attr : ATTRIBUTES) menus.register(attributeKey(attr.id));
            for (int slot = 0; slot < SKILL_PREVIEW_SLOTS; slot++) menus.register("mc_class_skill_" + slot);
            menus.dialogs.registerAction(plugin, "mmocore:menu", menus::click);
            Bukkit.getPluginManager().registerEvents(menus, plugin);
            active = menus;
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().warning("DialogEngine menus are unavailable: " + failure);
            if (menus != null) menus.unregister();
        }
    }

    public static void shutdown() {
        StudioMMOMenus menus = active;
        active = null;
        if (menus != null) menus.unregister();
    }

    private void unregister() {
        screens.clear();
        HandlerList.unregisterAll(this);
        try {
            if (DialogEngine.isEnabled()) dialogs.unregister(plugin);
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().warning("Could not unregister DialogEngine menus: " + failure);
        }
    }

    private void register(String name) {
        if (!dialogs.registerContainer(plugin, name, new DialogContainer() {
            @Override public Inventory inventory(Player player) {
                Screen screen = screens.get(player.getUniqueId());
                return screen == null ? null : screen.icons.get(name);
            }
            @Override public boolean mayTake(Player player, int slot, ItemStack stack) { return false; }
            @Override public boolean mayPlace(Player player, int slot, ItemStack stack) { return false; }
        })) throw new IllegalStateException("Could not register " + name);
    }

    public static boolean show(PlayerData data, View view) {
        StudioMMOMenus menus = active;
        return menus != null && menus.open(data, view, false);
    }

    private boolean open(PlayerData data, View view, boolean checkPermission) {
        if (!data.isFullyLoaded() || !data.isOnline() || !DialogEngine.isEnabled()) return false;
        Player player = data.getPlayer();
        if ((checkPermission && !player.hasPermission(view.permission)) || !dialogs.hasPage(ID, view.page)
            || !dialogs.canOpen(player, ID)) return false;
        if (view == View.CLASSES && CLASSES.stream().noneMatch(plugin.classManager::has)) return false;

        if (player.getOpenInventory().getTopInventory().getType() != InventoryType.CRAFTING) {
            player.closeInventory();
        }

        UUID id = player.getUniqueId();
        Screen next = new Screen(data, view);
        Screen previous = screens.put(id, next);
        if (dialogs.openPage(player, ID, view.page, Map.of(TICKET, next.ticket))) return true;
        if (previous == null) screens.remove(id, next);
        else screens.replace(id, next, previous);
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onOpen(DialogOpenEvent event) {
        if (!ID.equals(event.getDialogId())) return;
        Map<String, String> values = event.values();
        Player player = event.getPlayer();
        Screen screen = getScreen(player, values.get(TICKET));
        // The engine has already resolved the Studio page. Its compiled ID isn't the alias passed to openPage.
        if (screen == null) {
            event.setCancelled(true);
            return;
        }

        PlayerData data = screen.data;
        values.put("mc_name", dialogs.escape(player.getName()));
        values.put("mc_class", dialogs.escape(plain(data.getProfess().getName())));
        values.put("mc_level", String.valueOf(data.getLevel()));
        values.put("mc_class_points", String.valueOf(data.getClassPoints()));
        values.put("mc_attribute_points", String.valueOf(data.getAttributePoints()));
        flag(values, "mc_nav_classes", player.hasPermission(View.CLASSES.permission));
        flag(values, "mc_nav_attributes", player.hasPermission(View.ATTRIBUTES.permission));
        flag(values, "mc_nav_stats", player.hasPermission(View.STATS.permission));

        switch (screen.view) {
            case CLASSES:
                renderClasses(screen, values, player);
                break;
            case ATTRIBUTES:
                renderAttributes(screen, values);
                break;
            case STATS:
                renderStats(screen, values);
                break;
        }
    }

    private void renderClasses(Screen screen, Map<String, String> values, Player player) {
        PlayerData data = screen.data;
        List<String> classes = availableClasses();
        flag(values, "mc_class_selected", !classes.isEmpty());
        if (classes.isEmpty()) return;

        int index = focusedIndex(screen, classes);
        screen.selectedClass = classes.get(index);
        PlayerClass selected = plugin.classManager.getOrThrow(screen.selectedClass);
        values.put("mc_selected_class_id", selected.getId());
        values.put("mc_selected_name", dialogs.escape(plain(selected.getName())));
        values.put("mc_selected_status", classStatus(player, data, selected));
        String description = selected.getDescription().stream().map(StudioMMOMenus::plain)
            .filter(line -> !line.isEmpty()).findFirst().orElse("");
        if (description.codePointCount(0, description.length()) > 46)
            description = description.substring(0, description.offsetByCodePoints(0, 43)) + "...";
        values.put("mc_selected_description", dialogs.escape(description));
        flag(values, "mc_class_has_description", !description.isEmpty());
        flag(values, "mc_class_can_confirm", canConfirm(player, data, selected));

        for (String id : CLASSES) {
            PlayerClass choice = plugin.classManager.get(id);
            String key = "mc_class_" + id.toLowerCase(Locale.ROOT);
            flag(values, key + "_present", choice != null);
            if (choice != null) values.put(key + "_name", dialogs.escape(plain(choice.getName())));
        }
        renderClassSkills(screen, values, selected);
        for (Stat stat : STATS.subList(0, STARTER_STATS)) {
            values.put("mc_start_" + stat.key(), format(stat.id, selected.calculateBaseStat(stat.id, 1, data)));
        }
    }

    private List<String> availableClasses() {
        return CLASSES.stream().filter(plugin.classManager::has).collect(Collectors.toList());
    }

    private int focusedIndex(Screen screen, List<String> classes) {
        int selected = classes.indexOf(screen.selectedClass == null ? screen.data.getProfess().getId() : screen.selectedClass);
        return Math.max(0, selected);
    }

    private String classStatus(Player player, PlayerData data, PlayerClass selected) {
        if (selected.equals(data.getProfess())) return "Current class";
        if (selected.hasOption(ClassOption.NEEDS_PERMISSION)
            && !player.hasPermission("mmocore.class." + selected.getId().toLowerCase(Locale.ROOT))) return "Locked";
        if (data.getClassPoints() < 1) return "Requires 1 class point";
        return "Uses 1 class point";
    }

    private boolean canConfirm(Player player, PlayerData data, PlayerClass selected) {
        return !selected.equals(data.getProfess()) && data.getClassPoints() > 0
            && (!selected.hasOption(ClassOption.NEEDS_PERMISSION)
                || player.hasPermission("mmocore.class." + selected.getId().toLowerCase(Locale.ROOT)));
    }

    private void renderClassSkills(Screen screen, Map<String, String> values, PlayerClass selected) {
        List<ClassSkill> skills = selected.getConfiguredSkills();
        flag(values, "mc_class_has_skills", !skills.isEmpty());
        for (int slot = 0; slot < SKILL_PREVIEW_SLOTS; slot++) {
            String key = "mc_class_skill_" + slot;
            boolean present = slot < skills.size();
            flag(values, key + "_present", present);
            if (!present) {
                screen.icons.remove(key);
                continue;
            }
            ClassSkill skill = skills.get(slot);
            var handler = skill.getSkill();
            List<String> lore = new ArrayList<>(handler.getUiLore());
            lore.add(ChatColor.GRAY + "Unlock level: " + ChatColor.WHITE + skill.getUnlockLevel());
            putIcon(screen, key, tooltip(handler.getIcon().toItemStack().clone(), handler.getName(), lore));
        }
    }

    private void renderAttributes(Screen screen, Map<String, String> values) {
        PlayerData data = screen.data;
        values.put("mc_reset_points", String.valueOf(data.getAttributeReallocationPoints()));
        int spent = data.getAttributes().countPoints();
        values.put("mc_spent", String.valueOf(spent));
        flag(values, "mc_can_reset", spent > 0 && data.getAttributeReallocationPoints() > 0);
        flag(values, "mc_reset_pending", screen.resetPending);
        AttributeView attributeView = InventoryManager.ATTRIBUTE_VIEW;
        var inventory = attributeView.getItems().isEmpty() ? null : attributeView.newInventory(data);
        for (int index = 0; index < ATTRIBUTES.size(); index++) {
            Attribute definition = ATTRIBUTES.get(index);
            String key = attributeKey(definition.id);
            var attr = plugin.attributeManager.get(definition.id);
            flag(values, key + "_present", attr != null);
            if (attr == null) {
                screen.icons.remove(key);
                continue;
            }
            var instance = data.getAttributes().getInstance(attr);
            String progressKey = "mc_a" + index;
            int spentPoints = instance.getBase();
            values.put(progressKey, spentPoints + (attr.hasMax() ? " / " + attr.getMax() : ""));
            values.put(progressKey + "_value", String.valueOf(spentPoints));
            values.put(progressKey + "_max", String.valueOf(attr.getMax()));
            flag(values, progressKey + "_has_max", attr.hasMax());
            flag(values, key + "_can_add", data.getAttributePoints() > 0
                && (!attr.hasMax() || spentPoints < attr.getMax()));
            ItemStack configuredIcon = inventory == null ? null : inventory.getAttributeIcon(attr);
            if (configuredIcon != null) {
                putIcon(screen, key, configuredIcon);
                continue;
            }

            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Total attribute level: " + ChatColor.WHITE + instance.getTotal());
            attr.getBuffs().forEach(buff -> lore.add(ChatColor.GRAY + pretty(buff.getTargetStat()) + ": "
                + ChatColor.GREEN + "+" + format(buff.getTargetStat(), buff.getCoefficient()) + " per point"));
            putIcon(screen, key, tooltip(new ItemStack(definition.icon), attr.getName(), lore));
        }
    }

    private static String attributeKey(String id) {
        return "mc_attr_" + id.replace('-', '_');
    }

    private void renderStats(Screen screen, Map<String, String> values) {
        PlayerData data = screen.data;
        values.put("mc_exp", String.valueOf(Math.round(data.getExperience())));
        values.put("mc_next_exp", String.valueOf(data.getLevelUpExperience()));
        for (Stat stat : STATS) {
            values.put("mc_stat_" + stat.key(), format(stat.id, data.getStats().getStat(stat.id)));
            values.put("mc_base_" + stat.key(), format(stat.id, data.getStats().getBase(stat.id)));
        }
    }

    private void click(ClickContext context, String action) {
        if (!ID.equals(context.dialogId())) return;
        Player player = context.viewer();
        Screen screen = getScreen(player, context.get(TICKET));
        if (screen == null) return;
        switch (action) {
            case "classes":
                open(screen.data, View.CLASSES, true);
                break;
            case "attributes":
                open(screen.data, View.ATTRIBUTES, true);
                break;
            case "stats":
                open(screen.data, View.STATS, true);
                break;
            default:
                if (screen.view == View.CLASSES) clickClass(context, screen, action);
                if (screen.view == View.ATTRIBUTES) clickAttribute(context, screen, action);
        }
    }

    private void clickClass(ClickContext context, Screen screen, String action) {
        if (!context.viewer().hasPermission(View.CLASSES.permission)) return;
        if (action.startsWith("select_class ")) {
            String id = action.substring("select_class ".length());
            if (CLASSES.contains(id) && plugin.classManager.has(id) && !id.equals(screen.selectedClass)) {
                screen.selectedClass = id;
                context.refresh();
            }
            return;
        }
        if (!action.equals("confirm_class") || screen.selectedClass == null) return;
        PlayerClass choice = plugin.classManager.get(screen.selectedClass);
        if (choice == null || !ClassSelect.canChoose(screen.data, choice, false)) return;
        PlayerClass target = ClassSelect.findDeepestSubclass(screen.data, choice);
        if ("HUMAN".equals(target.getId())) return;
        if (ClassConfirmation.confirmClass(screen.data, target, false, true)) context.close();
    }

    private void clickAttribute(ClickContext context, Screen screen, String action) {
        if (!context.viewer().hasPermission(View.ATTRIBUTES.permission)) return;
        if (action.startsWith("add ")) {
            String id = action.substring(4);
            if (ATTRIBUTES.stream().noneMatch(attr -> attr.id.equals(id))) return;
            var attribute = plugin.attributeManager.get(id);
            if (attribute != null) AttributeView.allocate(screen.data, attribute, 1, false);
            screen.resetPending = false;
        } else if (action.equals("request_reset")) {
            screen.resetPending = screen.data.getAttributes().countPoints() > 0 && screen.data.getAttributeReallocationPoints() > 0;
        } else if (action.equals("cancel_reset")) {
            screen.resetPending = false;
        } else if (action.equals("confirm_reset") && screen.resetPending) {
            screen.resetPending = false;
            AttributeView.reallocate(screen.data);
        } else return;
        context.refresh();
    }

    private Screen getScreen(Player player, String ticket) {
        Screen screen = screens.get(player.getUniqueId());
        return screen != null && screen.ticket.equals(ticket) && PlayerData.has(player)
            && PlayerData.get(player) == screen.data && screen.data.isFullyLoaded() ? screen : null;
    }

    @EventHandler
    public void onClose(DialogCloseEvent event) {
        if (!ID.equals(event.getDialogId())) return;
        UUID id = event.getPlayer().getUniqueId();
        Screen screen = screens.get(id);
        if (screen != null && screen.ticket.equals(event.getValues().get(TICKET))) screens.remove(id, screen);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        screens.remove(event.getPlayer().getUniqueId());
    }

    private static void putIcon(Screen screen, String key, ItemStack stack) {
        screen.icons.computeIfAbsent(key, ignored -> Bukkit.createInventory(null, 9)).setItem(0, stack);
    }

    private static ItemStack tooltip(ItemStack item, String name, List<String> lore) {
        item.editMeta(meta -> {
            meta.setDisplayName(name);
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        });
        return item;
    }

    private static String plain(String text) {
        return ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text)).strip();
    }

    private static String pretty(String stat) {
        return stat.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static String format(String stat, double value) {
        return plain(StatManager.format(stat, value));
    }

    private static void flag(Map<String, String> values, String key, boolean enabled) {
        values.put(key, Boolean.toString(enabled));
    }

    private static final class Screen {
        final PlayerData data;
        final View view;
        final String ticket = UUID.randomUUID().toString();
        final Map<String, Inventory> icons = new HashMap<>();
        String selectedClass;
        boolean resetPending;

        Screen(PlayerData data, View view) {
            this.data = data;
            this.view = view;
        }
    }
}

