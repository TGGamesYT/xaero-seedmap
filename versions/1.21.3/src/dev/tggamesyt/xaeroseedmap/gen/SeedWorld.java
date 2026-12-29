package dev.tggamesyt.xaeroseedmap.gen;

import net.minecraft.world.entity.player.Player;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.RandomSequences;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.ServerLevelData;

/** A world whose chunks are whatever the {@link ChunkArea} of the current thread has generated. */
public final class SeedWorld extends ServerLevel {
    private final ThreadLocal<ChunkArea> area = new ThreadLocal<>();
    public final LevelStem options;

    SeedWorld(SeedServer server, LevelStorageSource.LevelStorageAccess session, ServerLevelData properties, ResourceKey<Level> key,
              LevelStem options, long seed) {
        super(server, Util.backgroundExecutor(), session, properties, key, options, SeedServer.NO_LISTENER, false,
                BiomeManager.obfuscateSeed(seed), List.of(), false, new RandomSequences(seed));
        this.options = options;
        NoiseCache.addTo(getChunkSource().randomState());
    }

    /** Where the player is. Terrain is generated outwards from there. */
    public volatile ChunkPos centre = ChunkPos.ZERO;

    void enter(ChunkArea current) {
        if (current == null) area.remove();
        else area.set(current);
    }

    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
        // "area" is still null while the constructor of the super class runs
        ChunkArea current = area == null ? null : area.get();
        return current == null ? null : current.chunkOrNull(x, z, status);
    }

    @Override
    public LevelLightEngine getLightEngine() {
        ChunkArea current = area == null ? null : area.get();
        return current == null ? LevelLightEngine.EMPTY : current.light();
    }

    private FluidFlow flow() {
        ChunkArea current = area == null ? null : area.get();
        return current == null ? null : current.flow();
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        ChunkArea current = area == null ? null : area.get();
        ProtoChunk chunk = current == null ? null : current.decorated(pos.getX() >> 4, pos.getZ() >> 4);
        // nothing flows into what isn't there
        return chunk == null ? Blocks.BEDROCK.defaultBlockState() : chunk.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int maxUpdateDepth) {
        FluidFlow flow = flow();
        return flow != null && flow.set(pos, state);
    }

    @Override
    public void scheduleTick(BlockPos pos, Fluid fluid, int delay) {
        FluidFlow flow = flow();
        if (flow != null) flow.schedule(pos, fluid, delay);
    }

    @Override public boolean addFreshEntity(Entity entity) { return false; }

    @Override public void levelEvent(Player source, int event, BlockPos pos, int data) {}

    @Override public void onBlockStateChange(BlockPos pos, BlockState before, BlockState after) {}

    @Override public void onStructureStartsAvailable(ChunkAccess chunk) {}
}
