package dev.tggamesyt.xaeroseedmap.terrain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.LeavesBlock;

/**
 * Puts trees on terrain that has none yet, as many of them as there usually are in each biome. They aren't at the right
 * places, but a forest looks like one until the real trees are there. Snow and ice are missing as well until then.
 */
final class Trees {
    /** At most one tree is in each square of this many blocks. */
    private static final int CELL = 4;
    private static final int HEIGHT = 5;

    /**
     * @param leaves what trees look like from above, the common ones more than once
     * @param snow what covers the ground, or null
     * @param ice what covers the water, or null
     */
    private record Kind(List<TileSamples.Look> leaves, double chance, double radius, TileSamples.Look snow, TileSamples.Look ice) {}

    private final Map<ResourceKey<Biome>, Kind> kinds = new HashMap<>();

    void add(TileSamples samples, int tileX, int tileZ) {
        int columns = TileSamples.WIDTH - 1;
        for (int z = -1; z < columns; z++) {
            for (int x = -1; x < columns; x++) {
                int i = TileSamples.index(x, z);
                if (samples.biome[i] < 0) continue;
                boolean covered = !samples.looks.get(samples.look[i]).covers().isEmpty();
                ResourceKey<Biome> biome = samples.biomes.get(samples.biome[i]);
                Kind kind = kinds.computeIfAbsent(biome, Trees::kind);
                TileSamples.Look frozen = covered ? kind.ice : kind.snow;
                if (frozen != null) samples.set(x, z, frozen, biome, samples.height[i], samples.topHeight[i]);
                if (covered || kind.leaves.isEmpty()) continue;
                long tree = tree(kind, tileX * 64 + x, tileZ * 64 + z);
                if (tree == 0) continue;
                TileSamples.Look look = kind.leaves.get((int) (tree >>> 40) % kind.leaves.size());
                samples.set(x, z, look, biome, samples.height[i] + HEIGHT, samples.height[i] + HEIGHT);
            }
        }
    }

    /** A number that belongs to the tree above a column, or 0 if there is none. */
    private static long tree(Kind kind, int x, int z) {
        int cellX = Math.floorDiv(x, CELL), cellZ = Math.floorDiv(z, CELL);
        for (int i = cellX - 1; i <= cellX + 1; i++) {
            for (int j = cellZ - 1; j <= cellZ + 1; j++) {
                long random = Mth.getSeed(i, 7, j) * 0x9E3779B97F4A7C15L;
                random ^= random >>> 29;
                if ((random >>> 8 & 0xFFFF) / 65536.0 >= kind.chance) continue;
                double dx = i * CELL + (random >>> 24 & 3) - x, dz = j * CELL + (random >>> 26 & 3) - z;
                if (dx * dx + dz * dz <= kind.radius * kind.radius) return random | 1;
            }
        }
        return 0;
    }

    private static Kind kind(ResourceKey<Biome> biome) {
        List<TileSamples.Look> leaves = new ArrayList<>();
        double total = 0, covered = 0;
        for (var entry : BiomePalette.get().looks(BiomePalette.key(biome, false, false))) {
            total += entry.getValue();
            if (!isTree(entry.getKey())) continue;
            covered += entry.getValue();
        }
        for (var entry : BiomePalette.get().looks(BiomePalette.key(biome, false, false))) {
            if (!isTree(entry.getKey())) continue;
            for (int i = 0; i < Math.ceil(20 * entry.getValue() / covered); i++) leaves.add(entry.getKey());
        }
        // how many blocks of trees there must be per cell, as some are above each other
        double area = -Math.log(1 - Math.min(0.9, covered / Math.max(1, total))) * CELL * CELL;
        double radius = Math.max(2.2, Math.sqrt(area / Math.PI));
        return new Kind(leaves, area / (radius * radius * Math.PI), radius, frozen(biome, false), frozen(biome, true));
    }

    /** What is seen most in a biome, if that is snow or ice. */
    private static TileSamples.Look frozen(ResourceKey<Biome> biome, boolean water) {
        TileSamples.Look look = BiomePalette.get().looks(BiomePalette.key(biome, water, false)).stream()
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (look == null) return null;
        boolean ice = look.covers().stream().anyMatch(cover -> cover.state().is(Blocks.ICE));
        return (water ? ice : look.state().is(Blocks.SNOW)) ? look : null;
    }

    private static boolean isTree(TileSamples.Look look) {
        return look.state().getBlock() instanceof LeavesBlock || look.state().getBlock() instanceof HugeMushroomBlock;
    }
}
