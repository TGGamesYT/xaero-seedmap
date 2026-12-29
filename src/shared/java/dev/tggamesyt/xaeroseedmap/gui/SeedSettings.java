package dev.tggamesyt.xaeroseedmap.gui;

import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;
import dev.tggamesyt.xaeroseedmap.terrain.Background;
import dev.tggamesyt.xaeroseedmap.terrain.SeedMap;
import xaero.lib.client.gui.CustomSettingEntry;
import xaero.lib.client.gui.GuiSettings;
import xaero.lib.client.gui.ISettingEntry;
import xaero.lib.client.gui.widget.Tooltip;
import xaero.lib.common.config.util.ConfigConstants;
import xaero.lib.common.gui.widget.TooltipInfo;
import xaero.map.gui.ScreenSwitchSettingEntry;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.levelgen.WorldOptions;

/** The mod's settings in those of Xaero's World Map. */
public final class SeedSettings {
    private static final String[] TYPES = {"minecraft:normal", "minecraft:large_biomes", "minecraft:amplified"};
    private static final int DISTANCE_STEP = 512;

    private SeedSettings() {}

    public static List<ISettingEntry> mainEntries() {
        return List.of(new ChangingEntry(SeedSettings::seedEntry), new ScreenSwitchSettingEntry("gui.xaeroseedmap.settings", SettingsScreen::new,
                new Tooltip("gui.xaeroseedmap.settings.tooltip"), true));
    }

    /** What the button on the world map opens. */
    static List<ISettingEntry> popupEntries() {
        List<ISettingEntry> list = generalEntries();
        list.add(new ScreenSwitchSettingEntry("gui.xaeroseedmap.choose.open", StructureScreen::new, new Tooltip("gui.xaeroseedmap.choose.tooltip"), true));
        return list;
    }

    /** Opens the screen to type the seed in, and shows the current one. */
    private static ScreenSwitchSettingEntry seedEntry() {
        Long seed = SeedMap.seed();
        return new ScreenSwitchSettingEntry(I18n.get("gui.xaeroseedmap.seed", seed == null ? I18n.get("gui.xaeroseedmap.seed.unknown") : seed),
                (parent, escape) -> new TextScreen(parent, escape, "seed", seed == null ? "" : seed.toString(), false, text -> {
                    // the same as when a world is created. Empty = found out by itself again
                    OptionalLong typed = WorldOptions.parseSeed(text);
                    SeedConfig.get().current().seed = typed.isPresent() ? typed.getAsLong() : null;
                    SeedConfig.get().save();
                    return true;
                }), new Tooltip("gui.xaeroseedmap.seed.tooltip"), inWorld());
    }

    private static ScreenSwitchSettingEntry backgroundEntry() {
        SeedConfig config = SeedConfig.get();
        String name = config.background == null ? I18n.get("gui.xaeroseedmap.background.none") : new File(config.background).getName();
        return new ScreenSwitchSettingEntry(I18n.get("gui.xaeroseedmap.background", name),
                (parent, escape) -> new TextScreen(parent, escape, "background", Objects.requireNonNullElse(config.background, ""), true, text -> {
                    String path = text.replace("\"", "").trim(); // Windows copies paths with quotes
                    if (!path.isEmpty() && !Background.canRead(path)) return false;
                    config.background = path.isEmpty() ? null : path;
                    config.save();
                    return true;
                }), new Tooltip("gui.xaeroseedmap.background.tooltip"), true);
    }

    /** An entry whose name changes. */
    private record ChangingEntry(Supplier<ISettingEntry> now) implements ISettingEntry {
        @Override
        public String getStringForSearch() {
            return now.get().getStringForSearch();
        }

        @Override
        public AbstractWidget createWidget(int x, int y, int width) {
            return now.get().createWidget(x, y, width);
        }
    }

    static boolean inWorld() {
        return SeedConfig.currentWorld() != null;
    }

    private static CustomSettingEntry<Boolean> toggle(Component name, String tooltip, Supplier<Boolean> get, Consumer<Boolean> set) {
        return new CustomSettingEntry<>(() -> false, name, tooltip == null ? null : new TooltipInfo(tooltip), false, get, 0, 1, i -> i == 1,
                value -> value ? ConfigConstants.ON : ConfigConstants.OFF, (before, value) -> {
                    set.accept(value);
                    SeedConfig.get().save();
                }, () -> true);
    }

    private static CustomSettingEntry<Boolean> toggle(String name, Supplier<Boolean> get, Consumer<Boolean> set) {
        return toggle(Component.translatable("gui.xaeroseedmap." + name), "gui.xaeroseedmap." + name + ".tooltip", get, set);
    }

    private static List<ISettingEntry> generalEntries() {
        SeedConfig config = SeedConfig.get();
        List<ISettingEntry> list = new ArrayList<>();
        list.add(new ChangingEntry(SeedSettings::seedEntry));
        // singleplayer worlds know their own type
        boolean server = inWorld() && Minecraft.getInstance().getSingleplayerServer() == null;
        list.add(new CustomSettingEntry<>(() -> false, Component.translatable("gui.xaeroseedmap.type"), new TooltipInfo("gui.xaeroseedmap.type.tooltip"),
                false, () -> Objects.requireNonNullElse(config.current().type, TYPES[0]), 0, TYPES.length - 1, i -> TYPES[i],
                type -> Component.translatable("generator." + type.replace(':', '.')), (before, type) -> {
                    config.current().type = type;
                    config.save();
                }, () -> server));
        list.add(toggle("terrain", () -> config.terrain, value -> config.terrain = value));
        list.add(toggle("minimap_terrain", () -> config.minimapTerrain, value -> config.minimapTerrain = value));
        list.add(toggle("structures", () -> config.structures, value -> config.structures = value));
        list.add(toggle("minimap_structures", () -> config.minimapStructures, value -> config.minimapStructures = value));
        list.add(new CustomSettingEntry<>(() -> false, Component.translatable("gui.xaeroseedmap.distance"), new TooltipInfo("gui.xaeroseedmap.distance.tooltip"),
                true, () -> config.distance, 1, 16, i -> i * DISTANCE_STEP, blocks -> Component.translatable("gui.xaeroseedmap.blocks", blocks),
                (before, blocks) -> {
                    config.distance = blocks;
                    config.save();
                }, () -> true));
        list.add(new ChangingEntry(SeedSettings::backgroundEntry));
        return list;
    }

    private static final class SettingsScreen extends GuiSettings {
        SettingsScreen(Screen parent, Screen escape) {
            super(Component.translatable("gui.xaeroseedmap.settings"), parent, escape, false);
            SeedConfig config = SeedConfig.get();
            List<ISettingEntry> list = generalEntries();
            for (StructureType type : StructureType.all()) {
                list.add(toggle(type.title(), null, () -> config.isShown(type.name()), shown -> config.setShown(type.name(), shown)));
            }
            entries = list.toArray(ISettingEntry[]::new);
        }
    }
}
