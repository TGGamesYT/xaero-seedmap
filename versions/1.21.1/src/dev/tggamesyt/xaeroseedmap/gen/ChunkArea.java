package dev.tggamesyt.xaeroseedmap.gen;

import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.LevelHeightAccessor;
import dev.tggamesyt.xaeroseedmap.mixin.NoiseGeneratorAccessor;
import dev.tggamesyt.xaeroseedmap.mixin.NoiseChunkInvoker;
import dev.tggamesyt.xaeroseedmap.mixin.ChunkAccessAccessor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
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
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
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
            ChunkStatus.STRUCTURE_STARTS, ChunkStatus.STRUCTURE_REFERENCES, ChunkStatus.BIOMES, ChunkStatus.NOISE,
            ChunkStatus.SURFACE, ChunkStatus.CARVERS, ChunkStatus.FEATURES
    };
    private static final int STARTS = 1, REFERENCES = 2, BIOMES = 3, NOISE = 4, SURFACE = 5, CARVERS = 6, FEATURES = 7;

    static final LevelLightEngine NO_LIGHT = new LevelLightEngine(new LightChunkGetter() {
        @Override public LightChunk getChunkForLighting(int x, int z) { return null; }
        @Override public BlockGetter getLevel() { return null; }
    }, false, false);

    public final SeedWorld world;
    public final int areaX, areaZ;
    private final int firstX, firstZ;
    private final ProtoChunk[] chunks = new ProtoChunk[WIDTH * WIDTH];
    private final byte[] done = new byte[WIDTH * WIDTH];
    private final boolean[] released = new boolean[WIDTH * WIDTH];
    private final boolean[] flowed = new boolean[WIDTH * WIDTH];
    private final Map<Long, Short> roughHeights = new HashMap<>();
    private final boolean[] finishedTiles = new boolean[TILES * TILES];
    private final StaticCache2D<GenerationChunkHolder> holders;
    private final Registry<Biome> biomes;
    private final RandomState noise;
    private final ChunkGenerator generator;
    private final LevelChunkSection empty;
    /** Those of the world, which takes much longer to tell them. */
    private final LevelHeightAccessor heights;
    private LevelLightEngine light = NO_LIGHT;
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
        this.biomes = world.registryAccess().registryOrThrow(Registries.BIOME);
        this.noise = world.getChunkSource().randomState();
        this.generator = world.getChunkSource().getGenerator();
        this.heights = LevelHeightAccessor.create(world.getMinBuildHeight(), world.getHeight());
        this.empty = new LevelChunkSection(biomes);
        this.surfaceOnly = surfaceOnly && generator instanceof NoiseBasedChunkGenerator noiseGenerator
                && noiseGenerator.generatorSettings().value().noiseSettings().minY() < 0 && generator.getSeaLevel() > 32;
        int radius = WIDTH / 2;
        this.holders = StaticCache2D.create(firstX + radius, firstZ + radius, radius, (x, z) -> new Holder(x, z));
    }

    private final class Holder extends GenerationChunkHolder {
        private final int x, z;

        Holder(int x, int z) {
            super(new ChunkPos(x, z));
            this.x = x;
            this.z = z;
        }

        @Override public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus status) { return chunkOrNull(x, z, status); }
        @Override public int getTicketLevel() { return 0; }
        @Override public int getQueueLevel() { return 0; }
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
        for (ChunkPos pos : order) require(pos.x, pos.z, FEATURES);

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
                require(x, z, CARVERS);
                if (done[index(x, z)] == CARVERS) Heightmap.primeHeightmaps(chunk(x, z), EnumSet.of(Heightmap.Types.WORLD_SURFACE));
            }
        }
    }

    /** Makes the world return this area's chunks on this thread while the action runs. */
    public void run(Runnable action) {
        world.enter(this);
        try {
            action.run();
        } finally {
            light = NO_LIGHT;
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
                if (released[index] || done[index] < NOISE) continue;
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
            case NOISE, SURFACE -> requireAround(x, z, 1, BIOMES);
            case FEATURES -> requireAround(x, z, 1, CARVERS);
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
            ProtoChunk chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, heights, biomes, null);
            // most chunks are only asked for their structures, so they can do without their own blocks
            Arrays.fill(chunk.getSections(), empty);
            chunks[index] = chunk;
            if (world.getServer().getWorldData().worldGenOptions().generateStructures()) {
                generator.createStructures(world.registryAccess(), world.getChunkSource().getGeneratorState(),
                        world.structureManager(), chunk, world.getStructureManager());
            }
            chunk.setPersistedStatus(status);
            return;
        }

        ProtoChunk chunk = chunks[index];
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
                for (int i = 0; i < sections.length; i++) sections[i] = new LevelChunkSection(biomes);
                if (generator instanceof NoiseBasedChunkGenerator noiseGenerator) {
                    if (surfaceOnly) prepareSurface(noiseGenerator, chunk, structures, top(chunk));
                    populateBiomes(noiseGenerator, chunk, structures);
                } else {
                    generator.createBiomes(noise, Blender.empty(), structures, chunk).join();
                }
            }
            case NOISE -> {
                if (generator instanceof NoiseBasedChunkGenerator noiseGenerator) {
                    int top = surfaceOnly ? top(chunk) : Integer.MAX_VALUE;
                    populateNoise(noiseGenerator, chunk, structures, top);
                    if (surfaceOnly && highest(chunk) >= top - 16) {
                        // higher than expected, so something may be missing
                        LevelChunkSection[] sections = chunk.getSections();
                        for (int i = 0; i < sections.length; i++) {
                            if (chunk.getSectionYFromSectionIndex(i) >= 0) sections[i] = new LevelChunkSection(biomes);
                        }
                        ((ChunkAccessAccessor) chunk).xaeroseedmap$setNoise(null);
                        for (Heightmap.Types type : ChunkStatus.NOISE.heightmapsAfter()) chunk.setHeightmap(type, new long[chunk.getOrCreateHeightmapUnprimed(type).getRawData().length]);
                        prepareNoise(noiseGenerator, chunk, structures, Integer.MAX_VALUE);
                        populateBiomes(noiseGenerator, chunk, structures);
                        populateNoise(noiseGenerator, chunk, structures, Integer.MAX_VALUE);
                    }
                } else {
                    generator.fillFromNoise(Blender.empty(), noise, structures, chunk).join();
                }
            }
            case SURFACE -> generator.buildSurface(region, structures, noise, chunk);
            case CARVERS -> {
                generator.applyCarvers(region, world.getSeed(), noise, world.getBiomeManager(), structures, chunk, GenerationStep.Carving.AIR);
                ((ChunkAccessAccessor) chunk).xaeroseedmap$setNoise(null);
            }
            case FEATURES -> {
                Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE));
                generator.applyBiomeDecoration(region, chunk, structures);
            }
            default -> throw new IllegalStateException();
        }
        chunk.setPersistedStatus(status);
    }

    private void populateNoise(NoiseBasedChunkGenerator generator, ProtoChunk chunk, StructureManager structures, int top) {
        NoiseSettings shape = shape(generator, chunk, top);
        int cell = shape.getCellHeight();
        int cells = Mth.floorDiv(shape.height(), cell);
        if (cells > 0) {
            ((NoiseGeneratorAccessor) (Object) generator).xaeroseedmap$fill(Blender.empty(), structures, noise, chunk, Mth.floorDiv(shape.minY(), cell), cells);
        }
    }

    /** Biomes high up in the air are the same as further down as far as anything on the map is concerned. */
    private void populateBiomes(NoiseBasedChunkGenerator generator, ProtoChunk chunk, StructureManager structures) {
        if (!surfaceOnly) {
            ((NoiseGeneratorAccessor) (Object) generator).xaeroseedmap$createBiomes(Blender.empty(), noise, structures, chunk);
            return;
        }
        ChunkPos pos = chunk.getPos();
        Climate.Sampler sampler = ((NoiseChunkInvoker) ((ChunkAccessAccessor) chunk).xaeroseedmap$getNoise()).xaeroseedmap$climate(noise.router(),
                generator.generatorSettings().value().spawnTarget());
        int highest = Math.min(top(chunk), chunk.getMaxBuildHeight()) - 16;
        LevelChunkSection copied = null;
        for (int y = chunk.getMinSection(); y <= chunk.getMaxSection() - 1; y++) {
            if (y < 0) continue;
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(y));
            if (y * 16 <= highest) {
                section.fillBiomesFromNoise(generator.getBiomeSource(), sampler, QuartPos.fromSection(pos.x), QuartPos.fromSection(y), QuartPos.fromSection(pos.z));
                copied = section;
            } else {
                LevelChunkSection from = copied;
                section.fillBiomesFromNoise((bx, by, bz, unused) -> from.getNoiseBiome(bx & 3, 3, bz & 3), sampler,
                        QuartPos.fromSection(pos.x), QuartPos.fromSection(y), QuartPos.fromSection(pos.z));
            }
        }
    }

    /** The height above which there is only air, rounded up to sections. */
    private int top(ProtoChunk chunk) {
        // structures can raise the ground
        if (!chunk.getAllReferences().isEmpty()) return Integer.MAX_VALUE;
        // the water level depends on the height up to four chunks away
        int highest = generator.getSeaLevel();
        int x = chunk.getPos().x, z = chunk.getPos().z;
        for (int i = x - 4; i <= x + 5; i++) for (int j = z - 4; j <= z + 5; j++) highest = Math.max(highest, roughHeight(i, j));
        return (highest + 48 + 15) / 16 * 16;
    }

    /** The height of the ground without peaks and overhangs at the corner of a chunk. */
    private int roughHeight(int x, int z) {
        return roughHeights.computeIfAbsent(ChunkPos.asLong(x, z), key -> {
            DensityFunction depth = noise.router().depth();
            return (short) (depth.compute(new DensityFunction.SinglePointContext(x * 16, 0, z * 16)) * 128);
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
        return !surfaceOnly ? shape : NoiseSettings.create(0, Math.min(top, shape.height() + shape.minY()), shape.noiseSizeHorizontal(), shape.noiseSizeVertical());
    }

    /** Fills the chunk with bedrock below y = 0, which nothing replaces, and sets up its noise for what is above that. */
    private void prepareSurface(NoiseBasedChunkGenerator generator, ProtoChunk chunk, StructureManager structures, int top) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; chunk.getSectionYFromSectionIndex(i) < 0; i++) {
            sections[i] = new LevelChunkSection(
                    new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.BEDROCK.defaultBlockState(), PalettedContainer.Strategy.SECTION_STATES),
                    new PalettedContainer<>(biomes.asHolderIdMap(), biomes.getHolder(0).orElseThrow(), PalettedContainer.Strategy.SECTION_BIOMES));
        }
        prepareNoise(generator, chunk, structures, top);
    }

    private void prepareNoise(NoiseBasedChunkGenerator generator, ProtoChunk chunk, StructureManager structures, int top) {
        NoiseSettings shape = shape(generator, chunk, top);
        ChunkPos pos = chunk.getPos();
        chunk.getOrCreateNoiseChunk(c -> new NoiseChunk(16 / shape.getCellWidth(), noise, pos.getMinBlockX(), pos.getMinBlockZ(), shape,
                Beardifier.forStructuresInChunk(structures, pos), generator.generatorSettings().value(),
                ((NoiseGeneratorAccessor) (Object) generator).xaeroseedmap$getFluidPicker().get(), Blender.empty()));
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
        @Override public int getMinBuildHeight() { return chunk.getMinBuildHeight(); }
    }
}
