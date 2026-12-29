package dev.tggamesyt.xaeroseedmap.structure;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * A kind of structure with its own icon, such as all villages.
 * @param name used in commands and in the config
 * @param icon row in structures.png, for structures without their own
 * @param rarity if two icons would overlap, the one with the higher number is shown
 */
public record StructureType(String name, int icon, int rarity) {
    public static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath("xaeroseedmap", "textures/icons/structures.png");
    public static final int ICON_SIZE = 16;
    public static final int ICON_COUNT = 28;

    /** Structures whose icon isn't that of their type. */
    private static final Map<String, Integer> OWN_ICONS = Map.of("village_desert", 6, "village_savanna", 7, "village_snowy", 8, "village_taiga", 9,
            "ocean_ruin_warm", 23);

    /** The game's structures by the start of their names, also some that only newer versions have. */
    private static final Map<String, StructureType> KNOWN = Map.ofEntries(
            Map.entry("mansion", new StructureType("woodland_mansions", 1, 100)),
            Map.entry("stronghold", new StructureType("strongholds", 2, 95)),
            Map.entry("ancient_city", new StructureType("ancient_cities", 3, 90)),
            Map.entry("trial_chambers", new StructureType("trial_chambers", 4, 85)),
            Map.entry("village", new StructureType("villages", 5, 80)),
            Map.entry("monument", new StructureType("ocean_monuments", 10, 75)),
            Map.entry("bastion_remnant", new StructureType("bastion_remnants", 11, 72)),
            Map.entry("fortress", new StructureType("nether_fortresses", 12, 71)),
            Map.entry("end_city", new StructureType("end_cities", 13, 70)),
            Map.entry("pillager_outpost", new StructureType("pillager_outposts", 14, 65)),
            Map.entry("jungle_pyramid", new StructureType("jungle_temples", 15, 60)),
            Map.entry("desert_pyramid", new StructureType("desert_pyramids", 16, 59)),
            Map.entry("igloo", new StructureType("igloos", 17, 58)),
            Map.entry("swamp_hut", new StructureType("swamp_huts", 18, 57)),
            Map.entry("abandoned_camp", new StructureType("abandoned_camps", 27, 55)),
            Map.entry("trail_ruins", new StructureType("trail_ruins", 19, 50)),
            Map.entry("shipwreck", new StructureType("shipwrecks", 20, 40)),
            Map.entry("ruined_portal", new StructureType("ruined_portals", 21, 35)),
            Map.entry("ocean_ruin", new StructureType("ocean_ruins", 22, 30)),
            Map.entry("buried_treasure", new StructureType("buried_treasures", 24, 20)),
            Map.entry("mineshaft", new StructureType("mineshafts", 25, 10)),
            Map.entry("nether_fossil", new StructureType("nether_fossils", 26, 5)));

    /** Structures of data packs and mods. They all have the compass as their icon. */
    private static final Map<ResourceLocation, StructureType> OTHERS = new ConcurrentHashMap<>();

    public static StructureType of(Holder<Structure> structure) {
        return of(structure.unwrapKey().orElseThrow().location());
    }

    /** The row in structures.png */
    public static int icon(ResourceLocation id) {
        Integer own = id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? OWN_ICONS.get(id.getPath()) : null;
        return own != null ? own : of(id).icon;
    }

    /** The size nearest to the wanted one, in pixels of the screen, at which all pixels of an icon are equally large. */
    public static int sharpSize(double wanted) {
        return Math.max(1, (int) Math.round(wanted / ICON_SIZE)) * ICON_SIZE;
    }

    public static StructureType of(ResourceLocation id) {
        if (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
            for (var entry : KNOWN.entrySet()) {
                if (id.getPath().equals(entry.getKey()) || id.getPath().startsWith(entry.getKey() + "_")) return entry.getValue();
            }
        }
        return OTHERS.computeIfAbsent(id, key -> new StructureType(key.toString(), 0, 45));
    }

    /** Whether this version of Minecraft has it. */
    private boolean exists() {
        String newer = switch (name) {
            case "trial_chambers" -> "trial_chambers";
            case "abandoned_camps" -> "abandoned_camp_forest";
            default -> null;
        };
        return newer == null || Structure.class.getResource("/data/minecraft/worldgen/structure/" + newer + ".json") != null;
    }

    /** All kinds, most rare ones first. */
    public static Iterable<StructureType> all() {
        return () -> java.util.stream.Stream.concat(KNOWN.values().stream(), OTHERS.values().stream()).filter(StructureType::exists)
                .sorted(java.util.Comparator.comparingInt(type -> -type.rarity)).iterator();
    }

    public Component title() {
        return Component.translatableWithFallback("structure.xaeroseedmap." + name, name);
    }
}
