package dev.tggamesyt.xaeroseedmap.gen;

import net.minecraft.world.ticks.ProtoChunkTicks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortList;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.ticks.SavedTick;

/**
 * Lets water and lava flow out of generated springs, as they do in the game soon after a chunk was loaded. Stands in for
 * the parts of the world that this needs: setting blocks and scheduling fluid ticks.
 */
final class FluidFlow {
    private static final int MOST_TICKS = 20_000;

    private record Scheduled(long time, int number, BlockPos pos, Fluid fluid) implements Comparable<Scheduled> {
        @Override
        public int compareTo(Scheduled other) {
            return time != other.time ? Long.compare(time, other.time) : Integer.compare(number, other.number);
        }
    }

    private final ChunkArea area;
    private final PriorityQueue<Scheduled> queue = new PriorityQueue<>();
    private final LongOpenHashSet queued = new LongOpenHashSet();
    private long time;
    private int number;

    FluidFlow(ChunkArea area) {
        this.area = area;
    }

    /** Adds the fluids of a chunk that the game would let flow, if they can be seen on the map. */
    void add(ProtoChunk chunk) {
        for (SavedTick<Fluid> tick : ((ProtoChunkTicks<Fluid>) chunk.getTicksForSerialization().fluids()).scheduledTicks()) add(chunk, tick.pos());
        ShortList[] lists = chunk.getPostProcessing();
        for (int i = 0; i < lists.length; i++) {
            if (lists[i] == null) continue;
            for (short packed : lists[i]) add(chunk, ProtoChunk.unpackOffsetCoordinates(packed, chunk.getSectionYFromSectionIndex(i), chunk.getPos()));
        }
    }

    private void add(ProtoChunk chunk, BlockPos pos) {
        Fluid fluid = chunk.getFluidState(pos).getType();
        if (!chunk.getFluidState(pos).isEmpty() && isOpen(chunk, pos)) schedule(pos, fluid, 0);
    }

    /** Whether there is sky above the block or one next to it. Under a ceiling anything can be on the map. */
    private boolean isOpen(ProtoChunk chunk, BlockPos pos) {
        if (area.world.dimensionType().hasCeiling()) return true;
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        for (int i = Math.max(0, x - 1); i <= Math.min(15, x + 1); i++)
            for (int j = Math.max(0, z - 1); j <= Math.min(15, z + 1); j++)
                if (pos.getY() >= chunk.getHeight(Heightmap.Types.WORLD_SURFACE, i, j)) return true;
        return false;
    }

    void schedule(BlockPos pos, Fluid fluid, int delay) {
        if (queued.add(pos.asLong())) queue.add(new Scheduled(time + delay, number++, pos.immutable(), fluid));
    }

    boolean set(BlockPos pos, BlockState state) {
        ProtoChunk chunk = area.decorated(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || area.world.isOutsideBuildHeight(pos)) return false;
        BlockState before = chunk.getBlockState(pos);
        if (before == state) return false;
        chunk.setBlockState(pos, state, false);
        if (state.getBlock() instanceof LiquidBlock) state.onPlace(area.world, pos, before, false);
        for (Direction direction : Direction.values()) {
            BlockPos next = pos.relative(direction);
            if (area.decorated(next.getX() >> 4, next.getZ() >> 4) == null) continue;
            BlockState neighbour = area.world.getBlockState(next);
            FluidState fluid = neighbour.getFluidState();
            if (fluid.isEmpty()) continue;
            schedule(next, fluid.getType(), fluid.getType().getTickDelay(area.world));
            if (neighbour.getBlock() instanceof LiquidBlock) neighbour.handleNeighborChanged(area.world, next, state.getBlock(), null, false);
        }
        return true;
    }

    void run() {
        for (int i = 0; i < MOST_TICKS && !queue.isEmpty(); i++) {
            Scheduled next = queue.remove();
            queued.remove(next.pos.asLong());
            time = next.time;
            BlockState state = area.world.getBlockState(next.pos);
            if (state.getFluidState().is(next.fluid)) state.getFluidState().tick(area.world, next.pos);
        }
    }
}
