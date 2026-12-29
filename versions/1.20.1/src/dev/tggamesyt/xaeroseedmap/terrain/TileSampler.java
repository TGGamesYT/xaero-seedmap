package dev.tggamesyt.xaeroseedmap.terrain;

import dev.tggamesyt.xaeroseedmap.gen.ChunkArea;
import dev.tggamesyt.xaeroseedmap.gen.SeedWorld;
import dev.tggamesyt.xaeroseedmap.mixin.MapPixelAccessor;
import xaero.map.MapProcessor;
import xaero.map.MapWriter;
import xaero.map.biome.BiomeGetter;
import xaero.map.cache.BlockStateShortShapeCache;
import xaero.map.region.MapBlock;
import xaero.map.region.Overlay;
import xaero.map.region.OverlayManager;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.ticks.LevelChunkTicks;

/** Looks at generated chunks with the very code Xaero's World Map looks at loaded chunks with. For one thread only. */
final class TileSampler {
    private final MapWriter writer;
    private final MapBlock pixel = new MapBlock();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    TileSampler(MapProcessor processor) {
        BiomeGetter biomes = new BiomeGetter() {
            @Override
            public ResourceKey<Biome> getBiome(Level world, BlockPos pos, Registry<Biome> registry) {
                return world.getBiome(pos).unwrapKey().orElse(UNKNOWN_BIOME);
            }
        };
        try {
            // a new one of the class that Xaero has for this mod loader
            writer = processor.getMapWriter().getClass().getConstructor(OverlayManager.class, BlockStateShortShapeCache.class, BiomeGetter.class)
                    .newInstance(new OverlayManager(), new BlockStateShortShapeCache(), biomes);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        writer.setMapProcessor(processor);
    }

    /** The settings of the map that decide about what blocks are looked at. */
    record Options(int caveStart, int caveDepth, boolean flowers, boolean ignoreHeightmaps) {
        boolean cave() { return caveStart != Integer.MAX_VALUE; }
        boolean fullCave() { return caveStart == Integer.MIN_VALUE; }
        /** The lowest visible height in caves. */
        int lowest() { return caveStart + 1 - caveDepth; }
    }

    private static final int CAVE_BAND = 64;

    /**
     * Settings whose samples are all taken once a tile is generated. In cave mode the map is seen from the height of
     * the player, which changes all the time, and looking takes far less time than generating.
     * @param from the lowest height caves are looked at from
     * @param size how many heights there are
     * @param base the settings for the lowest
     */
    record Group(int from, int size, Options base) {
        static Group of(Options options, SeedWorld world) {
            if (!options.cave() || options.fullCave()) return new Group(0, 1, options);
            // most of the Nether is needed sooner or later, but only a part of the caves in the Overworld
            int band = world.dimensionType().hasCeiling() ? 2 * CAVE_BAND : CAVE_BAND;
            int from = Math.floorDiv(options.caveStart, band) * band;
            return new Group(from, band, new Options(from, options.caveDepth, options.flowers, options.ignoreHeightmaps));
        }

        int indexOf(Options options) {
            return size == 1 ? 0 : options.caveStart - from;
        }

        /** Whether the map doesn't see down to y = 0 with any of the settings, or only from above. */
        boolean surfaceOnly() {
            return !base.cave() || !base.fullCave() && base.lowest() > 16;
        }

        /** Distinguishes the samples taken with these settings. */
        String name() {
            return (!base.cave() ? "surface" : base.fullCave() ? "cave" : "cave" + from + "-" + base.caveDepth)
                    + (base.flowers ? "" : "-noflowers") + (base.ignoreHeightmaps ? "-noheightmaps" : "");
        }
    }

    TileSamples[] sample(ChunkArea area, int tileX, int tileZ, Group group) {
        TileSamples[] result = new TileSamples[group.size];
        area.generateTile(tileX, tileZ);
        SeedWorld world = area.world;
        LevelChunk[] chunks = chunks(area, tileX, tileZ);

        if (group.base.cave()) {
            area.lightTile(tileX, tileZ, world.getMinBuildHeight(), world.dimensionType().hasSkyLight());
        } else {
            // Light is slow to calculate and rarely matters on the surface. First look without it to learn how deep
            // the map sees.
            result[0] = look(world, chunks, group.base, null);
            int lowest = Integer.MAX_VALUE;
            for (short height : result[0].height) lowest = Math.min(lowest, height);
            if (!area.lightTile(tileX, tileZ, lowest - 16, false)) return result;
        }
        for (int i = 0; i < group.size; i++) {
            Options base = group.base;
            Options options = i == 0 ? base : new Options(group.from + i, base.caveDepth, base.flowers, base.ignoreHeightmaps);
            result[i] = look(world, chunks, options, i == 0 ? null : result[i - 1]);
        }
        return result;
    }

    /** The same for terrain without trees, structures and the like, which is there much sooner. */
    TileSamples draft(ChunkArea area, int tileX, int tileZ, Options options) {
        area.draftTile(tileX, tileZ);
        SeedWorld world = area.world;
        if (options.cave()) area.lightTile(tileX, tileZ, world.getMinBuildHeight(), world.dimensionType().hasSkyLight());
        return look(world, chunks(area, tileX, tileZ), options, null);
    }

    private static LevelChunk[] chunks(ChunkArea area, int tileX, int tileZ) {
        LevelChunk[] chunks = new LevelChunk[36];
        for (int x = 0; x < 6; x++)
            for (int z = 0; z < 6; z++) chunks[x * 6 + z] = wrap(area.world, area.chunk(tileX * 4 - 1 + x, tileZ * 4 - 1 + z));
        return chunks;
    }

    private static LevelChunk wrap(SeedWorld world, ProtoChunk from) {
        LevelChunk chunk = new LevelChunk(world, from.getPos(), UpgradeData.EMPTY, new LevelChunkTicks<>(), new LevelChunkTicks<>(),
                0, from.getSections(), null, null);
        chunk.setHeightmap(Heightmap.Types.WORLD_SURFACE, from.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE).getRawData());
        return chunk;
    }

    /**
     * See the loop in {@link MapWriter#writeChunk}.
     * @param below what was seen from one block further down, or null
     */
    private TileSamples look(SeedWorld world, LevelChunk[] chunks, Options options, TileSamples below) {
        TileSamples samples = below == null ? new TileSamples() : new TileSamples(below);
        Registry<Biome> biomes = world.registryAccess().registryOrThrow(Registries.BIOME);
        int bottom = world.getMinBuildHeight(), top = world.getMaxBuildHeight();
        boolean cave = options.cave(), fullCave = options.fullCave();
        int lowest = cave && !fullCave ? Math.max(bottom, options.lowest()) : bottom;
        for (int z = -1; z <= 64; z++) {
            for (int x = -1; x <= 64; x++) {
                LevelChunk chunk = chunks[((x + 16) >> 4) * 6 + ((z + 16) >> 4)];
                int mapped = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
                int start = cave && !fullCave ? options.caveStart
                        : !options.ignoreHeightmaps && mapped >= bottom ? mapped : writer.getSectionBasedHeight(chunk, 64);
                if (below != null && sameAsBelow(chunk, x & 15, z & 15, start, lowest, mapped, world, below, TileSamples.index(x, z))) {
                    samples.copy(below, TileSamples.index(x, z));
                    continue;
                }
                writer.loadPixel(world, BuiltInRegistries.BLOCK, pixel, null, chunk, x & 15, z & 15, Math.min(start, top - 1), lowest, cave, fullCave,
                        mapped, false, options.ignoreHeightmaps, biomes, options.flowers, bottom, pos);
                samples.set(x, z, look(pixel), pixel.getBiome(), pixel.getHeight(), pixel.getTopHeight());
            }
        }
        return samples;
    }

    /**
     * Whether a cave column must look the same as from one block further down, which saves most of the work. The map
     * starts to see below the first air or fluid, so one more block of the same kind makes no difference.
     */
    private boolean sameAsBelow(LevelChunk chunk, int x, int z, int start, int lowest, int mapped, SeedWorld world, TileSamples below, int index) {
        if (world.dimensionType().hasSkyLight() && start == mapped) return false;
        TileSamples.Look look = below.looks.get(below.look[index]);
        boolean nothing = look.state().isAir() && look.covers().isEmpty();
        if (!nothing && (look.state().isAir() || below.height[index] < lowest)) return false;
        if (start >= world.getMaxBuildHeight()) return false;
        BlockState state = chunk.getBlockState(pos.set(x, start, z)), next = chunk.getBlockState(pos.set(x, start - 1, z));
        return state.getFluidState().isEmpty() && next.getFluidState().isEmpty()
                && state.getBlock() instanceof AirBlock == next.getBlock() instanceof AirBlock;
    }

    private static TileSamples.Look look(MapBlock pixel) {
        List<TileSamples.Cover> covers = pixel.getNumberOfOverlays() == 0 ? List.of()
                : pixel.getOverlays().stream().map(TileSampler::cover).toList();
        MapPixelAccessor access = (MapPixelAccessor) pixel;
        return new TileSamples.Look(pixel.getState(), access.xaeroseedmap$getLight(), access.xaeroseedmap$isGlowing(), covers);
    }

    private static TileSamples.Cover cover(Overlay overlay) {
        BlockState state = overlay.getState();
        MapPixelAccessor access = (MapPixelAccessor) overlay;
        return new TileSamples.Cover(state, access.xaeroseedmap$getLight(), access.xaeroseedmap$isGlowing(), (byte) overlay.getOpacity());
    }
}
