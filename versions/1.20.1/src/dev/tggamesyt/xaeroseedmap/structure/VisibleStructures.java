package dev.tggamesyt.xaeroseedmap.structure;

import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.terrain.SeedMap;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

public final class VisibleStructures {
    private VisibleStructures() {}

    /**
     * The structures to show on a map. If the map is zoomed out so far that icons would overlap, only the rarest of
     * those close together are shown.
     * @param scale pixels per block
     * @param iconSize in pixels
     */
    public static Collection<FoundStructure> get(ResourceKey<Level> dimension, double centreX, double centreZ, double width, double height,
                                                 double scale, double iconSize) {
        SeedMap map = SeedMap.get();
        if (map == null || !SeedConfig.get().structures) return List.of();
        StructureFinder finder = map.structures(dimension);
        if (finder == null) return List.of();
        double halfX = width / 2 / scale, halfZ = height / 2 / scale;
        Collection<FoundStructure> found = finder.find(Mth.floor(centreX), Mth.floor(centreZ),
                Mth.floor(centreX - halfX), Mth.floor(centreZ - halfZ),
                Mth.floor(centreX + halfX), Mth.floor(centreZ + halfZ));
        int spacing = Mth.smallestEncompassingPowerOfTwo((int) (iconSize / scale));
        if (spacing <= 64) return found;
        Map<Long, FoundStructure> shown = new HashMap<>();
        for (FoundStructure structure : found) {
            shown.merge(ChunkPos.asLong(Math.floorDiv(structure.x(), spacing), Math.floorDiv(structure.z(), spacing)), structure,
                    (a, b) -> a.type().rarity() >= b.type().rarity() ? a : b);
        }
        return shown.values();
    }
}
