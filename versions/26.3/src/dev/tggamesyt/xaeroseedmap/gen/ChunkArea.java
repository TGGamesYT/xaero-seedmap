package dev.tggamesyt.xaeroseedmap.gen;

import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.DensitySamplerSet;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.core.Holder;
import dev.tggamesyt.xaeroseedmap.mixin.BlenderInvoker;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Set;
import java.util.HashSet;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.LevelHeightAccessor;
import dev.tggamesyt.xaeroseedmap.mixin.NoiseGeneratorAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * Runs Minecraft's own world generation steps for a square of {@value #TILES} x {@value #TILES} map tiles of 4 x 4
 * chunks, by itself and on one thread. Chunks are only advanced as far as the tile asked for needs them to be.
 */
public final class ChunkArea {
    /** Tiles of 64 blocks along one side. */
    public static final int TILES = 8;
    private static final int CHUNKS = TILES * 4;
    /** Structures starting up to this many chunks outside can reach into the area. */
    private static final int MARGIN = 12;
    private static final int WIDTH = CHUNKS + 2 * MARGIN;

    private static final ChunkStatus[] STEPS = {
            ChunkStatus.STRUCTURE_STARTS, ChunkStatus.STRUCTURE_REFERENCES, ChunkStatus.BIOMES, ChunkStatus.TERRAIN, ChunkStatus.FEATURES
    };
    private static final int STARTS = 1, REFERENCES = 2, BIOMES = 3, TERRAIN = 4, FEATURES = 5;

    public final SeedWorld world;
    public final int areaX, areaZ;
    private final int firstX, firstZ;
    private final SeedChunk[] chunks = new SeedChunk[WIDTH * WIDTH];
    private final byte[] done = new byte[WIDTH * WIDTH];
    private final boolean[] released = new boolean[WIDTH * WIDTH];
    private final boolean[] flowed = new boolean[WIDTH * WIDTH];
    private final Map<Long, Short> roughHeights = new HashMap<>();
    private final boolean[] finishedTiles = new boolean[TILES * TILES];
    private final StaticCache2D<GenerationChunkHolder> holders;
    private final PalettedContainerFactory containers;
    private final RandomState noise;
    private final DensitySamplerSet samplers;
    private final ChunkGenerator generator;
    private final LevelChunkSection empty;
    /** Those of the world, which takes much longer to tell them. */
    private final LevelHeightAccessor heights;
    private LevelLightEngine light = LevelLightEngine.EMPTY;
    private FluidFlow flow;
    public long lastUsed;

    /** Whether everything below y = 0 is left solid, because it can't be seen from above. Saves a third of the time. */
    private final boolean surfaceOnly;

    /**
     * @param areaX position in units of one area, so in units of 512 blocks
     * @param surfaceOnly whether only what can be seen from above matters
     */
    public ChunkArea(SeedWorld world, int areaX, int areaZ, boolean surfaceOnly) {
        this.world = world;
        this.areaX = areaX;
        this.areaZ = areaZ;
        this.firstX = areaX * CHUNKS - MARGIN;
        this.firstZ = areaZ * CHUNKS - MARGIN;
        this.containers = PalettedContainerFactory.create(world.registryAccess());
        this.noise = world.getChunkSource().randomState();
        this.samplers = noise.samplersWithContext(SamplerContext.builder().enableCaches().build());
        this.generator = world.getChunkSource().getGenerator();
        this.heights = LevelHeightAccessor.create(world.getMinY(), world.getHeight());
        this.empty = new LevelChunkSection(containers);
        this.surfaceOnly = surfaceOnly && generator instanceof NoiseBasedChunkGenerator noiseGenerator
                && noiseGenerator.generatorSettings().value().noiseSettings().minY() < 0 && generator.getSeaLevel() > 32;
        int radius = WIDTH / 2;
        this.holders = StaticCache2D.create(firstX + radius, firstZ + radius, radius, (x, z) -> new ChunkHolder(x, z));
    }

    private final class ChunkHolder extends GenerationChunkHolder {
        private final int x, z;

        ChunkHolder(int x, int z) {
            super(new ChunkPos(x, z));
            this.x = x;
            this.z = z;
        }

        @Override public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus status) { return chunkOrNull(x, z, status); }
        @Override protected void addSaveDependency(CompletableFuture<?> future) {}
        @Override public int getTicketLevel() { return 0; }
        @Override public int getQueueLevel() { return 0; }
    }

    private final class SeedChunk extends ProtoChunk {
        /** The heights in which blocks may be replaced, if not all. */
        private LevelHeightAccessor limits;

        SeedChunk(ChunkPos pos) {
            super(pos, UpgradeData.EMPTY, heights, containers, null);
        }

        @Override
        public LevelHeightAccessor getHeightAccessorForGeneration() {
            return limits == null ? this : limits;
        }
    }

    /** Thrown by {@link #generateTile} if it was told to stop. The area can go on from there later. */
    public static final class Stopped extends RuntimeException {
        private Stopped() {
            super(null, null, false, false);
        }
    }

    /** Asked before each step. Nothing is lost by stopping, so it can happen at any time. */
    public BooleanSupplier stop = () -> false;

    private int index(int x, int z) {
        int i = x - firstX, j = z - firstZ;
        return i < 0 || j < 0 || i >= WIDTH || j >= WIDTH ? -1 : i * WIDTH + j;
    }

    ChunkAccess chunkOrNull(int x, int z, ChunkStatus status) {
        int index = index(x, z);
        ProtoChunk chunk = index < 0 ? null : chunks[index];
        return chunk == null || chunk.getPersistedStatus().isBefore(status) ? null : chunk;
    }

    public ProtoChunk chunk(int x, int z) {
        return chunks[index(x, z)];
    }

    /** A chunk that has everything in it, or null if it isn't that far. */
    ProtoChunk decorated(int x, int z) {
        int index = index(x, z);
        return index < 0 || done[index] < FEATURES || released[index] ? null : chunks[index];
    }

    FluidFlow flow() {
        return flow;
    }

    LevelLightEngine light() {
        return light;
    }

    /**
     * Generates everything that map tile (tileX, tileZ) and the blocks right next to it need. Afterwards the chunks of
     * the tile and one more chunk on each side are complete.
     */
    public void generateTile(int tileX, int tileZ) {
        int chunkX = tileX * 4, chunkZ = tileZ * 4;
        // features reach into the neighbouring chunks, so one ring more than what is looked at has to be decorated
        List<ChunkPos> order = new ArrayList<>();
        for (int x = chunkX - 2; x < chunkX + 6; x++)
            for (int z = chunkZ - 2; z < chunkZ + 6; z++) order.add(new ChunkPos(x, z));
        // Which of two overlapping trees is there depends on which chunk came first. In the game that is the one nearer to the player.
        ChunkPos centre = world.centre;
        order.sort(Comparator.comparingInt((ChunkPos pos) -> pos.getChessboardDistance(centre)).thenComparingInt(pos -> pos.distanceSquared(centre)));
        for (ChunkPos pos : order) require(pos.x(), pos.z(), FEATURES);

        flow = new FluidFlow(this);
        for (int x = chunkX - 1; x < chunkX + 5; x++) {
            for (int z = chunkZ - 1; z < chunkZ + 5; z++) {
                if (flowed[index(x, z)]) continue;
                flowed[index(x, z)] = true;
                flow.add(chunk(x, z));
            }
        }
        flow.run();
        flow = null;
    }

    /** Generates only the ground of a map tile, without what stands on it. That can be finished with {@link #generateTile} later. */
    public void draftTile(int tileX, int tileZ) {
        for (int x = tileX * 4 - 1; x < tileX * 4 + 5; x++) {
            for (int z = tileZ * 4 - 1; z < tileZ * 4 + 5; z++) {
                require(x, z, TERRAIN);
            }
        }
    }

    /** Makes the world return this area's chunks on this thread while the action runs. */
    public void run(Runnable action) {
        world.enter(this);
        try {
            action.run();
        } finally {
            light = LevelLightEngine.EMPTY;
            world.enter(null);
        }
    }

    /** Lets go of the blocks that no tile still to come needs. */
    public void finishTile(int tileX, int tileZ) {
        finishedTiles[(tileX - areaX * TILES) * TILES + tileZ - areaZ * TILES] = true;
        for (int i = 0; i < WIDTH; i++) {
            next:
            for (int j = 0; j < WIDTH; j++) {
                int index = i * WIDTH + j;
                if (released[index] || done[index] < TERRAIN) continue;
                int minX = Math.max(0, Math.floorDiv(i - MARGIN - 4, 4)), maxX = Math.min(TILES - 1, Math.floorDiv(i - MARGIN + 4, 4));
                int minZ = Math.max(0, Math.floorDiv(j - MARGIN - 4, 4)), maxZ = Math.min(TILES - 1, Math.floorDiv(j - MARGIN + 4, 4));
                for (int x = minX; x <= maxX; x++)
                    for (int z = minZ; z <= maxZ; z++) if (!finishedTiles[x * TILES + z]) continue next;
                Arrays.fill(chunks[index].getSections(), empty);
                released[index] = true;
            }
        }
    }

    /** False once the blocks of the tile are gone, after which the area has to be generated again. */
    public boolean canGenerate(int tileX, int tileZ) {
        return !finishedTiles[(tileX - areaX * TILES) * TILES + tileZ - areaZ * TILES];
    }

    private void require(int x, int z, int step) {
        int index = index(x, z);
        if (done[index] >= step) return;
        if (step > STARTS) require(x, z, step - 1);
        switch (step) {
            case REFERENCES -> requireAround(x, z, 8, STARTS);
            case TERRAIN -> requireAround(x, z, 1, BIOMES);
            case FEATURES -> requireAround(x, z, 1, TERRAIN);
            default -> {}
        }
        if (stop.getAsBoolean()) throw new Stopped();
        run(x, z, index, step);
        done[index] = (byte) step;
    }

    private void requireAround(int x, int z, int radius, int step) {
        for (int i = x - radius; i <= x + radius; i++)
            for (int j = z - radius; j <= z + radius; j++) require(i, j, step);
    }

    private void run(int x, int z, int index, int number) {
        ChunkStatus status = STEPS[number - 1];
        if (number == STARTS) {
            SeedChunk chunk = new SeedChunk(new ChunkPos(x, z));
            // most chunks are only asked for their structures, so they can do without their own blocks
            Arrays.fill(chunk.getSections(), empty);
            chunks[index] = chunk;
            if (world.getServer().getWorldGenSettings().options().generateStructures()) {
                generator.createStructures(world.registryAccess(), world.getChunkSource().getGeneratorState(),
                        world.structureManager(), chunk, world.getStructureTemplateManager(), world.dimension());
            }
            chunk.setPersistedStatus(status);
            return;
        }

        SeedChunk chunk = chunks[index];
        ChunkStep step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(status);
        WorldGenRegion region = new WorldGenRegion(world, holders, step, chunk) {
            @Override
            public BlockEntity getBlockEntity(BlockPos pos) {
                BlockEntity entity = super.getBlockEntity(pos);
                // a dungeon down there looks for its spawner, which the bedrock has not let through
                return entity == null && surfaceOnly && pos.getY() < 0 ? new SpawnerBlockEntity(pos, Blocks.SPAWNER.defaultBlockState()) : entity;
            }
        };
        StructureManager structures = world.structureManager().forWorldGenRegion(region);
        switch (number) {
            case REFERENCES -> generator.createReferences(region, structures, chunk);
            case BIOMES -> {
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) sections[i] = new LevelChunkSection(containers);
                if (surfaceOnly) {
                    for (int i = 0; chunk.getSectionYFromSectionIndex(i) < 0; i++) {
                        // nothing replaces bedrock
                        sections[i] = new LevelChunkSection(new PalettedContainer<>(Blocks.BEDROCK.defaultBlockState(), containers.blockStatesStrategy()), containers.createForBiomes());
                    }
                }
                fillBiomes(chunk, surfaceOnly ? top(chunk) : Integer.MAX_VALUE);
            }
            case TERRAIN -> {
                Set<Holder<Biome>> biomes = new HashSet<>();
                for (int i = x - 1; i <= x + 1; i++) for (int j = z - 1; j <= z + 1; j++) chunk(i, j).collectBiomesInPalette(biomes);
                if (generator instanceof NoiseBasedChunkGenerator noiseGenerator) {
                    int top = surfaceOnly ? top(chunk) : Integer.MAX_VALUE;
                    buildTerrain(noiseGenerator, chunk, structures, region, biomes, top);
                    if (surfaceOnly && highest(chunk) >= top - 16) {
                        // higher than expected, so something may be missing
                        LevelChunkSection[] sections = chunk.getSections();
                        for (int i = 0; i < sections.length; i++) {
                            if (chunk.getSectionYFromSectionIndex(i) >= 0) sections[i] = new LevelChunkSection(containers);
                        }
                        for (Heightmap.Types type : EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG)) {
                            chunk.setHeightmap(type, new long[chunk.getOrCreateHeightmapUnprimed(type).getRawData().length]);
                        }
                        fillBiomes(chunk, Integer.MAX_VALUE);
                        chunk.collectBiomesInPalette(biomes);
                        buildTerrain(noiseGenerator, chunk, structures, region, biomes, Integer.MAX_VALUE);
                    }
                } else {
                    generator.buildTerrain(chunk, Blender.empty(), noise, structures, region.getBiomeManager(), region, biomes).join();
                }
                Heightmap.primeHeightmaps(chunk, ChunkStatus.FINAL_HEIGHTMAPS);
            }
            case FEATURES -> generator.applyBiomeDecoration(region, chunk, structures);
            default -> throw new IllegalStateException();
        }
        chunk.setPersistedStatus(status);
    }

    private void buildTerrain(NoiseBasedChunkGenerator generator, SeedChunk chunk, StructureManager structures, WorldGenRegion region,
                              Set<Holder<Biome>> biomes, int top) {
        NoiseSettings shape = shape(generator, chunk, top);
        NoiseGeneratorAccessor steps = (NoiseGeneratorAccessor) (Object) generator;
        MaterialRule materials = generator.generatorSettings().value().materialRule().value();
        try (NoiseChunk noiseChunk = steps.xaeroseedmap$createNoise(chunk, structures, Blender.empty(), noise, shape)) {
            steps.xaeroseedmap$fill(noiseChunk, chunk);
            chunk.limits = LevelHeightAccessor.create(shape.minY(), shape.height());
            noise.surfaceSystem().buildSurface(noise, region.getBiomeManager(), new WorldGenerationContext(generator, world), chunk, noiseChunk, materials, biomes);
            chunk.limits = null;
            // there is nothing to carve outside, and it isn't known whether there would be water
            Blender inside = BlenderInvoker.xaeroseedmap$create(new Long2ObjectOpenHashMap<>(), new Long2ObjectOpenHashMap<>(),
                    (x, y, z) -> y >= shape.minY() && y < shape.minY() + shape.height());
            steps.xaeroseedmap$carve(chunk, inside, noiseChunk, noise, region.getBiomeManager(), region, materials);
        }
    }

    /** Biomes high up in the air are the same as further down as far as anything on the map is concerned. */
    private void fillBiomes(ProtoChunk chunk, int top) {
        int x = QuartPos.fromSection(chunk.getPos().x()), z = QuartPos.fromSection(chunk.getPos().z());
        int first = surfaceOnly ? 0 : chunk.getMinSectionY(), last = Math.min(top / 16 - 1, chunk.getMaxSectionY());
        BiomeResolver biomes = generator.getBiomeSource().createResolverForChunk(noise.createClimateSampler(SamplerContext.builder().enableCaches().build()),
                x, QuartPos.fromSection(first), z, 4, QuartPos.fromSection(last - first + 1), 4);
        for (int y = first; y <= chunk.getMaxSectionY(); y++) {
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(y));
            LevelChunkSection highest = y <= last ? null : chunk.getSection(chunk.getSectionIndexFromSectionY(last));
            section.fillBiomesFromNoise(highest == null ? biomes : (bx, by, bz) -> highest.getNoiseBiome(bx & 3, 3, bz & 3), x, QuartPos.fromSection(y), z);
        }
    }

    /** The height above which there is only air, rounded up to sections. */
    private int top(ProtoChunk chunk) {
        // structures can raise the ground
        if (!chunk.getAllReferences().isEmpty()) return Integer.MAX_VALUE;
        // the water level depends on the height up to four chunks away
        int highest = generator.getSeaLevel();
        int x = chunk.getPos().x(), z = chunk.getPos().z();
        for (int i = x - 4; i <= x + 5; i++) for (int j = z - 4; j <= z + 5; j++) highest = Math.max(highest, roughHeight(i, j));
        return (highest + 48 + 15) / 16 * 16;
    }

    /** The height of the ground without peaks and overhangs at the corner of a chunk. */
    private int roughHeight(int x, int z) {
        return roughHeights.computeIfAbsent(ChunkPos.pack(x, z), key -> {
            DensityFunction depth = ((NoiseBasedChunkGenerator) generator).generatorSettings().value().noiseRouter().depth();
            return (short) (samplers.sampleValue(depth, x * 16, 0, z * 16) * 128);
        });
    }

    private static int highest(ProtoChunk chunk) {
        Heightmap heights = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        int highest = Integer.MIN_VALUE;
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) highest = Math.max(highest, heights.getFirstAvailable(x, z));
        return highest;
    }

    private NoiseSettings shape(NoiseBasedChunkGenerator generator, ProtoChunk chunk, int top) {
        NoiseSettings shape = generator.generatorSettings().value().noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
        return !surfaceOnly ? shape : NoiseSettings.create(0, Math.min(top, shape.height() + shape.minY()));
    }

    /**
     * Calculates the light in a tile, whose chunks must be complete. Only light sources from minY upwards count.
     * @return false if there is nothing to calculate
     */
    public boolean lightTile(int tileX, int tileZ, int minY, boolean skyLight) {
        int chunkX = tileX * 4 - 1, chunkZ = tileZ * 4 - 1;
        boolean needed = skyLight;
        for (int x = chunkX; x < chunkX + 6 && !needed; x++)
            for (int z = chunkZ; z < chunkZ + 6 && !needed; z++) needed = hasLightSource(chunk(x, z), minY);
        if (!needed) return false;

        LightChunk[] views = new LightChunk[36];
        LevelLightEngine provider = new LevelLightEngine(new LightChunkGetter() {
            @Override
            public LightChunk getChunkForLighting(int x, int z) {
                int i = x - chunkX, j = z - chunkZ;
                return i < 0 || j < 0 || i >= 6 || j >= 6 ? null : views[i * 6 + j];
            }

            @Override public BlockGetter getLevel() { return world; }
        }, true, skyLight);
        for (int x = chunkX; x < chunkX + 6; x++) {
            for (int z = chunkZ; z < chunkZ + 6; z++) {
                ProtoChunk chunk = chunk(x, z);
                if (skyLight) chunk.initializeLightSources();
                views[(x - chunkX) * 6 + z - chunkZ] = new LightView(chunk, minY);
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (!sections[i].hasOnlyAir()) {
                        provider.updateSectionStatus(SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(i)), false);
                    }
                }
            }
        }
        for (int x = chunkX; x < chunkX + 6; x++)
            for (int z = chunkZ; z < chunkZ + 6; z++) provider.propagateLightSources(new ChunkPos(x, z));
        while (provider.hasLightWork()) provider.runLightUpdates();
        light = provider;
        return true;
    }

    private static boolean hasLightSource(ProtoChunk chunk, int minY) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = sections.length - 1; i >= 0; i--) {
            if (SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)) + 15 < minY) return false;
            if (!sections[i].hasOnlyAir() && sections[i].maybeHas(state -> state.getLightEmission() != 0)) return true;
        }
        return false;
    }

    /** A chunk without the light sources that are too deep to be seen on the map. */
    private record LightView(ProtoChunk chunk, int minY) implements LightChunk {
        @Override
        public void findBlockLightSources(BiConsumer<BlockPos, BlockState> callback) {
            chunk.findBlockLightSources((pos, state) -> {
                if (pos.getY() >= minY) callback.accept(pos, state);
            });
        }

        @Override public ChunkSkyLightSources getSkyLightSources() { return chunk.getSkyLightSources(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return chunk.getBlockState(pos); }
        @Override public FluidState getFluidState(BlockPos pos) { return chunk.getFluidState(pos); }
        @Override public int getHeight() { return chunk.getHeight(); }
        @Override public int getMinY() { return chunk.getMinY(); }
    }
}
