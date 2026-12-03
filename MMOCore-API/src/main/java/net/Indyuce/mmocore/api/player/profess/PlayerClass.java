package net.Indyuce.mmocore.api.player.profess;

import io.lumine.mythic.lib.MythicLib;
import io.lumine.mythic.lib.UtilityMethods;
import io.lumine.mythic.lib.api.MMOLineConfig;
import io.lumine.mythic.lib.api.player.EquipmentSlot;
import io.lumine.mythic.lib.gui.util.IconOptions;
import io.lumine.mythic.lib.player.modifier.ModifierSource;
import io.lumine.mythic.lib.player.particle.ParticleInformation;
import io.lumine.mythic.lib.player.skill.PassiveSkill;
import io.lumine.mythic.lib.script.Script;
import io.lumine.mythic.lib.skill.SimpleSkill;
import io.lumine.mythic.lib.skill.Skill;
import io.lumine.mythic.lib.skill.handler.MythicLibSkillHandler;
import io.lumine.mythic.lib.skill.handler.SkillHandler;
import io.lumine.mythic.lib.skill.trigger.TriggerType;
import io.lumine.mythic.lib.util.FileUtils;
import io.lumine.mythic.lib.util.PostLoadAction;
import io.lumine.mythic.lib.util.PreloadedObject;
import net.Indyuce.mmocore.MMOCore;
import net.Indyuce.mmocore.api.player.PlayerData;
import net.Indyuce.mmocore.api.player.profess.event.EventTrigger;
import net.Indyuce.mmocore.api.player.profess.resource.ManaDisplayOptions;
import net.Indyuce.mmocore.api.player.profess.resource.PlayerResource;
import net.Indyuce.mmocore.api.player.profess.resource.ResourceRegeneration;
import net.Indyuce.mmocore.api.util.MMOCoreUtils;
import net.Indyuce.mmocore.api.util.math.formula.LinearValue;
import net.Indyuce.mmocore.experience.EXPSource;
import net.Indyuce.mmocore.experience.ExperienceObject;
import net.Indyuce.mmocore.experience.curve.ExperienceCurve;
import net.Indyuce.mmocore.experience.droptable.ExperienceTable;
import net.Indyuce.mmocore.player.stats.StatInfo;
import net.Indyuce.mmocore.skill.ClassSkill;
import net.Indyuce.mmocore.skill.RegisteredSkill;
import net.Indyuce.mmocore.skill.binding.SkillSlot;
import net.Indyuce.mmocore.skill.cast.ComboMap;
import net.Indyuce.mmocore.skilltree.tree.SkillTree;
import net.Indyuce.mmocore.util.formula.FormulaFailsafeException;
import net.Indyuce.mmocore.util.formula.ScalingFormula;
import net.md_5.bungee.api.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.logging.Level;

public class PlayerClass implements ExperienceObject, PreloadedObject {
    private final String name, id, actionBarFormat;
    private final List<String> description = new ArrayList<>(), attrDescription = new ArrayList<>();
    private final IconOptions icon;
    private final Map<ClassOption, Boolean> options = new HashMap<>();
    private final int maxLevel, displayOrder;

    @NotNull
    private final ManaDisplayOptions manaDisplay;

    @NotNull
    private final ExperienceCurve expCurve;

    @Nullable
    private final ExperienceTable expTable;

    @Nullable
    private final ParticleInformation castParticle;

    private final List<SkillSlot> skillSlots = new ArrayList<>();
    private final List<SkillTree> skillTrees = new ArrayList<>();
    private final List<PassiveSkill> classScripts = new ArrayList<>();
    private final Map<String, ScalingFormula> stats = new HashMap<>();
    private final Map<String, ClassSkill> skills = new LinkedHashMap<>();
    private final List<ClassSkill> configuredSkills = new ArrayList<>();
    private final List<Subclass> subclasses = new ArrayList<>();
    private final Map<PlayerResource, ResourceRegeneration> resourceHandlers = new HashMap<>();

    @Nullable
    private final ComboMap comboMap;

    private final PostLoadAction postLoadAction = new PostLoadAction(config -> {
        if (config.contains("subclasses"))
            for (String key : config.getConfigurationSection("subclasses").getKeys(false))
                try {
                    subclasses.add(new Subclass(
                            MMOCore.plugin.classManager
                                    .getOrThrow(key.toUpperCase().replace("-", "_").replace(" ", "_")),
                            config.getInt("subclasses." + key)));
                } catch (IllegalArgumentException exception) {
                    MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load subclass '" + key + "' from class '"
                            + getId() + "': " + exception.getMessage());
                }
    });

    public PlayerClass(String id, ConfigurationSection config) {
        postLoadAction.cacheConfig(config);

        this.id = UtilityMethods.enumName(id);

        name = MythicLib.plugin.parseColors(config.getString("display.name", "INVALID DISPLAY NAME"));
        icon = IconOptions.from(config.get("display.item", "GRASS_BLOCK"));

        for (String string : config.getStringList("display.lore"))
            description.add(ChatColor.GRAY + MythicLib.plugin.parseColors(string));
        for (String string : config.getStringList("display.attribute-lore"))
            attrDescription.add(ChatColor.GRAY + MythicLib.plugin.parseColors(string));
        manaDisplay = config.contains("mana") ? new ManaDisplayOptions(config.getConfigurationSection("mana"))
                : ManaDisplayOptions.DEFAULT;
        maxLevel = config.getInt("max-level");
        displayOrder = config.getInt("display.order");
        actionBarFormat = config.contains("action-bar") ? config.getString("action-bar") : null;

        // Exp curve
        ExperienceCurve expCurve = ExperienceCurve.DEFAULT;
        try {
            expCurve = ExperienceCurve.fromConfig(config.getString("exp-curve"));
        } catch (Throwable exception) {
            MMOCore.log(Level.WARNING, "Could not load exp curve from class '" + id + "': " + exception.getMessage());
        }
        this.expCurve = expCurve;

        // Main exp table
        ExperienceTable expTable = null;
        if (config.contains("exp-table"))
            try {
                expTable = MMOCore.plugin.experience.loadExperienceTable(config.get("exp-table"));
            } catch (RuntimeException exception) {
                MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load exp table from class '" + id + "': " + exception.getMessage());
            }
        this.expTable = expTable;

        // Skill trees
        if (config.contains("skill-trees"))
            for (String str : config.getStringList("skill-trees"))
                try {
                    skillTrees.add(MMOCore.plugin.skillTreeManager.get(str));
                } catch (Exception e) {
                    MMOCore.log(Level.WARNING, "Skill tree '" + str + "' not found for player class " + getId());
                }

        // Class-specific scripts
        if (config.contains("scripts"))
            for (String key : config.getConfigurationSection("scripts").getKeys(false))
                try {
                    final TriggerType trigger = TriggerType.valueOf(UtilityMethods.enumName(key));
                    final Script script = MythicLib.plugin.getSkills().loadScript(config.get("scripts." + key));
                    final Skill castSkill = new SimpleSkill(new MythicLibSkillHandler(script));
                    final PassiveSkill skill = new PassiveSkill("MMOCoreClassScript", trigger, castSkill, EquipmentSlot.OTHER, ModifierSource.OTHER);
                    classScripts.add(skill);
                } catch (IllegalArgumentException exception) {
                    MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load script '" + key + "' from class '" + id + "': " + exception.getMessage());
                }

        // Load different combos
        ComboMap comboMap = null;
        if (config.contains("key-combos"))
            try {
                comboMap = new ComboMap(config.getConfigurationSection("key-combos"));
            } catch (Exception exception) {
                MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load combo map from class '" + id + "': " + exception.getMessage());
            }
        this.comboMap = comboMap;

        // Triggers (DEPRECATED)
        if (config.contains("triggers"))
            for (String key : config.getConfigurationSection("triggers").getKeys(false))
                try {
                    String format = key.toLowerCase().replace("_", "-").replace(" ", "-");
                    eventTriggers.put(format, new EventTrigger(format, config.getStringList("triggers." + key)));
                } catch (IllegalArgumentException exception) {
                    MMOCore.log(Level.WARNING, "Could not load trigger '" + key + "' from class '" + id + "':" + exception.getMessage());
                }

        // Class STATS, not attributes (historical reasons)
        if (config.contains("attributes"))
            for (String key : config.getConfigurationSection("attributes").getKeys(false))
                try {
                    stats.put(UtilityMethods.enumName(key), ScalingFormula.fromConfig(config.get("attributes." + key)));
                } catch (IllegalArgumentException exception) {
                    MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load stat info '" + key + "' from class '"
                            + id + "': " + exception.getMessage());
                }
        // Class skills
        for (var registered : MythicLib.plugin.getSkills().getHandlers()) {
            final var key = registered.getId();
            final boolean configured = config.contains("skills." + key);
            final var classSkill = configured
                    ? new ClassSkill(registered, config.getConfigurationSection("skills." + key))
                    : new ClassSkill(registered, 1, 1, false);
            skills.put(key, classSkill);
            if (configured) configuredSkills.add(classSkill);
        }
        configuredSkills.sort(Comparator.comparingInt(ClassSkill::getUnlockLevel)
                .thenComparing(skill -> skill.getSkill().getId()));

        // Skill slots
        // Must load after class skills.
        final var skillSlotsConfig = config.getConfigurationSection("skill-slots");
        if (skillSlotsConfig != null)
            FileUtils.iterateConfigSectionList(
                    skillSlotsConfig,
                    skillSlots,
                    configSection -> new SkillSlot(this, configSection),
                    index -> new SkillSlot(index, "true", "&eUnconfigured Skill Slot " + MMOCoreUtils.intToRoman(index), new ArrayList<>(), false, true, new ArrayList<>()),
                    (key, exception) -> MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load skill slot '" + key + "' from class '" + getId() + "': " + exception.getMessage()));


        // Casting particle
        ParticleInformation castingParticle;
        try {
            castingParticle = config.contains("cast-particle") ? ParticleInformation.fromConfig(config.get("cast-particle")) : null;
        } catch (Exception exception) {
            MMOCore.log(Level.WARNING, "Could not load casting mode particle of class '" + getId() + "': " + exception.getMessage());
            castingParticle = null;
        }
        this.castParticle = castingParticle;

        // Other class options
        if (config.contains("options"))
            for (String key : config.getConfigurationSection("options").getKeys(false))
                try {
                    setOption(ClassOption.valueOf(key.toUpperCase().replace("-", "_").replace(" ", "_")),
                            config.getBoolean("options." + key));
                } catch (IllegalArgumentException exception) {
                    MMOCore.plugin.getLogger().log(Level.WARNING,
                            "Could not load option '" + key + "' from class '" + getId() + "': " + exception.getMessage());
                }

        // Experience sources
        if (config.contains("main-exp-sources")) {
            for (String key : config.getStringList("main-exp-sources"))
                try {
                    MMOCore.plugin.experience.registerSource(MMOCore.plugin.loadManager.loadExperienceSource(new MMOLineConfig(key), this));
                } catch (RuntimeException exception) {
                    MMOCore.plugin.getLogger().log(Level.WARNING, "Could not load exp source '" + key + "' from class '"
                            + id + "': " + exception.getMessage());
                }
        }

        /*
         * Must make sure all the resourceHandlers are registered
         * when the placer class is initialized.
         */
        for (PlayerResource resource : PlayerResource.values()) {
            if (config.isConfigurationSection("resource." + resource.name().toLowerCase()))
                try {
                    resourceHandlers.put(resource, new ResourceRegeneration(resource,
                            config.getConfigurationSection("resource." + resource.name().toLowerCase())));
                } catch (IllegalArgumentException exception) {
                    MMOCore.log(Level.WARNING, "Could not load special " + resource.name().toLowerCase() + " regen from class '"
                            + id + "': " + exception.getMessage());
                    resourceHandlers.put(resource, new ResourceRegeneration(resource));
                }
            else
                resourceHandlers.put(resource, new ResourceRegeneration(resource));
        }
    }

    /**
     * Used to generate the default Human class if no one is specified
     * after loading all the player classes.
     * <p>
     * This is a very basic class that will make sure MMOCore can still
     * continue to run without having to stop the server because some
     * option was not provided.
     */
    public PlayerClass(String id, String name, Material material) {
        this.id = id;
        this.name = name;
        manaDisplay = ManaDisplayOptions.DEFAULT;
        maxLevel = 0;
        displayOrder = 0;
        expCurve = ExperienceCurve.DEFAULT;
        expTable = null;
        comboMap = null;
        castParticle = null;
        actionBarFormat = null;
        this.icon = new IconOptions(material);
        setOption(ClassOption.DISPLAY, false);
        setOption(ClassOption.DEFAULT, false);
        for (PlayerResource resource : PlayerResource.values())
            resourceHandlers.put(resource, new ResourceRegeneration(resource));
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    @Override
    public @NotNull String getKey() {
        return "class_" + getId();
    }

    @NotNull
    public ManaDisplayOptions getManaDisplay() {
        return manaDisplay;
    }

    @NotNull
    public ResourceRegeneration getHandler(PlayerResource resource) {
        return resourceHandlers.get(resource);
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    public boolean hasMaxLevel() {
        return maxLevel > 0;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }

    @NotNull
    @Override
    public PostLoadAction getPostLoadAction() {
        return postLoadAction;
    }

    @Override
    public @NotNull ExperienceCurve getExpCurve() {
        return expCurve;
    }

    @NotNull
    public Collection<ClassSkill> getSkills() {
        return skills.values();
    }

    @NotNull
    public List<ClassSkill> getConfiguredSkills() {
        return Collections.unmodifiableList(configuredSkills);
    }


    @NotNull
    public ExperienceTable getExperienceTable() {
        return Objects.requireNonNull(expTable, "Class has no exp table");
    }

    @Override
    public boolean hasExperienceTable() {
        return expTable != null;
    }

    @NotNull
    public IconOptions getRawIcon() {
        return icon;
    }

    @Nullable
    public ParticleInformation getCastParticle() {
        return castParticle;
    }

    public List<String> getDescription() {
        return description;
    }

    public List<String> getAttributeDescription() {
        return attrDescription;
    }

    public void setOption(ClassOption option, boolean value) {
        options.put(option, value);
    }

    public boolean hasOption(ClassOption option) {
        return options.getOrDefault(option, option.getDefault());
    }

    @Override
    public void giveExperience(PlayerData playerData, double experience, @Nullable Location hologramLocation, EXPSource source) {
        hologramLocation = !MMOCore.plugin.getConfig().getBoolean("display-main-class-exp-holograms") ? null : hologramLocation;
        playerData.giveExperience(experience, source, hologramLocation, true);
    }

    @Override
    public boolean shouldHandle(PlayerData playerData) {
        return equals(playerData.getProfess());
    }

    /**
     * @return A list of passive skills which correspond to class
     *         scripts wrapped in a format recognized by MythicLib.
     *         Class scripts are handled just like
     *         passive skills
     */
    @NotNull
    public List<PassiveSkill> getScripts() {
        return classScripts;
    }

    public void setDefaultStatFormula(String type, ScalingFormula formula) {
        stats.put(UtilityMethods.enumName(type), formula);
    }

    public double calculateBaseStat(@NotNull String stat, int level, @NotNull PlayerData player) {
        try {
            return getStatInfo(stat).evaluate(level, player);
        } catch (FormulaFailsafeException exception) {
            exception.log("Could not evaluate base stat %s for class %s", stat, getId());
            return exception.getFailsafe();
        }
    }

    public List<Subclass> getSubclasses() {
        return subclasses;
    }

    /**
     * Recursive method which checks if the given class
     * is a child of the current class in the 'subclass tree'.
     *
     * @param profess Some player class
     * @return If given class is a subclass of the current class
     */
    public boolean hasSubclass(PlayerClass profess) {
        for (Subclass sub : subclasses)
            if (sub.getProfess().equals(profess) || sub.getProfess().hasSubclass(profess))
                return true;
        return false;
    }

    public boolean hasSlot(int slot) {
        return 1 <= slot && slot <= skillSlots.size();
    }

    public List<SkillTree> getSkillTrees() {
        return skillTrees;
    }

    @Nullable
    public SkillSlot getSkillSlot(int slot) {
        return hasSlot(slot) ? skillSlots.get(slot - 1) : null;
    }

    @NotNull
    public List<SkillSlot> getSlots() {
        return skillSlots;
    }

    @Nullable
    public ClassSkill getSkill(SkillHandler<?> skill) {
        return getSkill(skill.getId());
    }

    @Deprecated
    public ClassSkill getSkill(RegisteredSkill skill) {
        return getSkill(skill.getHandler());
    }

    @Nullable
    public ClassSkill getSkill(String id) {
        return skills.get(id);
    }

    public Set<String> getStats() {
        return stats.keySet();
    }

    @Nullable
    public ComboMap getComboMap() {
        return comboMap;
    }

    @NotNull
    private ScalingFormula getStatInfo(String stat) {
        var found = stats.get(stat);
        return found == null ? StatInfo.valueOf(stat).getDefaultFormula() : found;
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof PlayerClass && ((PlayerClass) obj).id.equals(id);
    }

    @Nullable
    public String getActionBar() {
        return actionBarFormat;
    }

    public boolean hasActionBar() {
        return actionBarFormat != null;
    }

    //region Deprecated

    @Deprecated
    public double calculateBaseStat(String stat, int level) {
        return calculateBaseStat(stat, level, null);
    }

    @Deprecated
    public ItemStack getIcon() {
        return icon.toItemStack();
    }

    @Deprecated
    private final Map<String, EventTrigger> eventTriggers = new HashMap<>();

    @Deprecated
    public void setDefaultStatFormula(String type, LinearValue formula) {
        setDefaultStatFormula(UtilityMethods.enumName(type), formula.adapt());
    }

    @Deprecated
    public Set<String> getEventTriggers() {
        return eventTriggers.keySet();
    }

    @Deprecated
    public boolean hasEventTriggers(String name) {
        return eventTriggers.containsKey(name);
    }

    @Deprecated
    public EventTrigger getEventTriggers(String name) {
        return eventTriggers.get(name);
    }

    @Deprecated
    public boolean hasSkill(RegisteredSkill skill) {
        return hasSkill(skill.getHandler().getId());
    }

    @Deprecated
    public boolean hasSkill(String id) {
        return skills.containsKey(id);
    }

    //endregion
}
