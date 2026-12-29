package dev.tggamesyt.xaeroseedmap.terrain;

import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.biome.Biomes;
import dev.tggamesyt.xaeroseedmap.gen.SeedWorld;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Guesses what terrain looks like from the noise it will be generated from, which is a few hundred times faster than
 * generating it. Used for what is far away or not generated yet.
 */
final class Preview {
    private final SeedWorld world;
    private final ChunkGenerator generator;
    private final RandomState noise;
    private final BiomeSource biomes;
    private final TileSampler.Options options;
    /** Whether the height of the ground can be told from the depth noise, as in the overworld. */
    private final boolean depthIsHeight;
    private final int seaLevel;
    private final Map<String, float[]> colours = new HashMap<>();

    Preview(SeedWorld world, TileSampler.Options options) {
        this.world = world;
        this.options = options;
        generator = world.getChunkSource().getGenerator();
        noise = world.getChunkSource().randomState();
        biomes = generator.getBiomeSource();
        seaLevel = generator.getSeaLevel();
        depthIsHeight = biomes instanceof MultiNoiseBiomeSource && generator instanceof NoiseBasedChunkGenerator noiseGenerator
                && Math.abs(depth(noiseGenerator, 0) - depth(noiseGenerator, 128) - 1) < 0.01;
    }

    private float depth(NoiseBasedChunkGenerator generator, int y) {
        return noise.sampleBlockValueUncached(generator.generatorSettings().value().noiseRouter().depth(), 0, y, 0);
    }

    /** Pixels per sample for an overview. In the End each sample takes much longer. */
    int overviewStep() {
        return depthIsHeight || options.cave() ? 2 : 4;
    }

    /**
     * @param shift blocks along the side of a tile, which has 64 x 64 pixels, as a power of two
     * @param step pixels per sample, a power of two
     */
    int[] paint(int previewX, int previewZ, int shift, int step, TilePainter painter) {
        int count = 64 / step, width = count + 1, blocks = (1 << shift) / count;
        int startX = (previewX << shift) + blocks / 2, startZ = (previewZ << shift) + blocks / 2;
        // the caches in this are only for one thread
        Climate.Sampler sampler = noise.createClimateSampler(SamplerContext.builder().enableCaches().build());
        BiomeResolver biomeAt = biomes.createResolver(sampler);
        int[] heights = new int[width * width];
        float[][] samples = new float[width * width][];
        boolean[] open = new boolean[width * width];
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < width; j++) {
                int x = startX + (i - 1) * blocks, z = startZ + (j - 1) * blocks;
                Point point = point(x, z, sampler, biomeAt);
                heights[i * width + j] = Math.max(point.height, seaLevel);
                open[i * width + j] = point.open;
                samples[i * width + j] = colour(point, painter);
            }
        }
        int[] result = new int[64 * 64];
        for (int i = 1; i < width; i++) {
            for (int j = 1; j < width; j++) {
                float[] colour = samples[i * width + j];
                int argb = 0;
                if (colour != null) {
                    int rise = heights[i * width + j] - (heights[i * width + j - 1] + heights[(i - 1) * width + j - 1]) / 2;
                    float slope = !open[i * width + j] ? 1 : Math.max(0.75F, Math.min(1 + rise * 1.2F / blocks, 1.2F));
                    argb = (int) colour[3] << 24 | channel(colour[0] * slope) << 16 | channel(colour[1] * slope) << 8 | channel(colour[2] * slope);
                }
                for (int px = 0; px < step; px++)
                    for (int pz = 0; pz < step; pz++) result[((j - 1) * step + pz) * 64 + (i - 1) * step + px] = argb;
            }
        }
        return result;
    }

    /** @param open whether this is the surface and not a cave */
    private record Point(int height, ResourceKey<Biome> biome, boolean open) {}

    private Point point(int x, int z, Climate.Sampler sampler, BiomeResolver biomeAt) {
        int height = 0;
        Holder<Biome> biome = null;
        boolean open = !options.cave();
        if (depthIsHeight && !options.fullCave()) {
            Climate.TargetPoint point = sampler.sample(x >> 2, 0, z >> 2);
            height = (int) (Climate.unquantizeCoord(point.depth()) * 128);
            biome = ((MultiNoiseBiomeSource) biomes).getNoiseBiome(new Climate.TargetPoint(point.temperature(),
                    point.humidity(), point.continentalness(), point.erosion(), 0, point.weirdness()));
            // what is below the open sky is seen in caves as well
            int top = Math.max(height, seaLevel);
            open = open || top <= options.caveStart();
            if (options.cave() && open && top < options.lowest()) biome = null;
        } else if (open) {
            height = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, world, noise);
            biome = height <= world.getMinY() ? null : biomeAt.getNoiseBiome(x >> 2, height >> 2, z >> 2);
        }
        if (!open) {
            height = options.fullCave() ? 64 : options.caveStart();
            biome = biomeAt.getNoiseBiome(x >> 2, height >> 2, z >> 2);
        }
        return new Point(height, biome == null ? null : biome.unwrapKey().orElse(null), open);
    }

    /** The biome at the surface, or null if there is nothing. */
    ResourceKey<Biome> biome(int x, int z) {
        Climate.Sampler sampler = noise.createClimateSampler(SamplerContext.builder().enableCaches().build());
        return point(x, z, sampler, biomes.createResolver(sampler)).biome;
    }

    private static int channel(float value) {
        return Math.min(255, (int) value);
    }

    /** The average colour of a biome on the map. */
    private float[] colour(Point point, TilePainter painter) {
        ResourceKey<Biome> biome = point.biome;
        // most of what isn't open in the Overworld is solid
        if (biome == null || !point.open && depthIsHeight && !options.fullCave()) return null;
        boolean water = point.open && point.height < seaLevel - 1;
        String key = BiomePalette.key(biome, water, !point.open);
        synchronized (colours) {
            if (colours.containsKey(key)) return colours.get(key);
            float[] colour = averageColour(key, point.open, biome, painter);
            if (colour == null && point.open) {
                colour = averageColour(BiomePalette.key(biome, !water, false), true, biome, painter);
                // not seen anywhere yet, so plain grass or water in the colour that it has in this biome
                if (colour == null) colour = averageColour(BiomePalette.key(Biomes.PLAINS, water, false), true, biome, painter);
            }
            colours.put(key, colour);
            return colour;
        }
    }

    private float[] averageColour(String key, boolean open, ResourceKey<Biome> biome, TilePainter painter) {
        List<Map.Entry<TileSamples.Look, Integer>> looks = BiomePalette.get().looks(key);
        if (looks.isEmpty()) return null;
        // a flat tile with one row of pixels for each
        TileSamples flat = new TileSamples();
        int height = options.cave() && !options.fullCave() ? options.caveStart() - options.caveDepth() / 2 : Math.max(seaLevel, 63);
        // the map saves the light of the sky only in cave mode
        boolean lit = open && options.cave();
        for (int z = -1; z <= 64; z++) {
            TileSamples.Look look = looks.get(Math.floorMod(z, looks.size())).getKey();
            if (lit) look = look.lit();
            for (int x = -1; x <= 64; x++) {
                flat.set(x, z, look, biome, height, height);
            }
        }
        int[] painted = painter.paint(flat, 0, 0);
        float[] sum = new float[4];
        float total = 0;
        for (int i = 0; i < Math.min(64, looks.size()); i++) {
            int argb = painted[i * 64 + 32];
            float weight = looks.get(i).getValue();
            sum[0] += (argb >> 16 & 255) * weight;
            sum[1] += (argb >> 8 & 255) * weight;
            sum[2] += (argb & 255) * weight;
            sum[3] += (argb >>> 24) * weight;
            total += weight;
        }
        for (int i = 0; i < 4; i++) sum[i] /= total;
        return sum;
    }
}
