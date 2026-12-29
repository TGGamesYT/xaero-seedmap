package dev.tggamesyt.xaeroseedmap.terrain;

import net.minecraft.client.color.block.BlockTintSource;
import xaero.lib.platform.ClientOnlyServices;
import xaero.lib.client.level.block.BlockTextureColorUtils;
import xaero.map.MapProcessor;
import xaero.map.biome.BiomeColorCalculator;
import xaero.map.biome.BlockTintProvider;
import xaero.map.cache.BlockStateShortShapeCache;
import xaero.map.cache.BrokenBlockTintCache;
import xaero.map.cache.placeholder.PlaceholderBlockGetter;
import xaero.map.misc.CachedFunction;
import xaero.map.region.MapBlock;
import xaero.map.region.MapRegion;
import xaero.map.region.MapTile;
import xaero.map.region.MapTileChunk;
import xaero.map.region.MapUpdateFastConfig;
import xaero.map.region.Overlay;
import xaero.map.region.OverlayManager;
import xaero.map.world.MapDimension;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FluidState;

/** Turns samples into colours with the very code Xaero's World Map uses. For one thread only. */
final class TilePainter {
    /** The state of the map the colours depend on. Must be created on the client thread. */
    static final class Settings {
        final MapProcessor processor;
        final ClientLevel world;
        final MapDimension dimension;
        final Registry<Block> blocks;
        final Registry<Biome> biomes;
        final Registry<DimensionType> dimensionTypes;
        final MapUpdateFastConfig config;
        final float red, green, blue;

        Settings(MapProcessor processor, MapDimension dimension) {
            this.processor = processor;
            this.dimension = dimension;
            world = processor.getWorld();
            blocks = processor.getWorldBlockRegistry();
            biomes = processor.worldBiomeRegistry;
            dimensionTypes = processor.getWorldDimensionTypeRegistry();
            config = new MapUpdateFastConfig(processor);
            red = dimension.getShadowR();
            green = dimension.getShadowG();
            blue = dimension.getShadowB();
        }
    }

    private final Settings settings;
    private final TileSampler.Options options;
    // not Xaero's own instance, as that one is for the client thread
    private final BlockTextureColorUtils textureColors = textureColors();
    private final ShortBlocks shortBlocks = new ShortBlocks();
    private final Tints tints;
    private final MapTileChunk tileChunk;
    private final OverlayManager overlays = new OverlayManager();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private TileSamples samples;
    private int blockX, blockZ;

    TilePainter(Settings settings, TileSampler.Options options) {
        this.settings = settings;
        this.options = options;
        int start = options.caveStart();
        int layer = start == Integer.MAX_VALUE || start == Integer.MIN_VALUE ? start : start >> 4;
        BiomeColorCalculator calculator = new BiomeColorCalculator() {
            @Override
            public ResourceKey<Biome> getBiomeAtPos(BlockPos pos, MapTile tile, int caveLayer, MapProcessor processor) {
                int biome = samples.biome[TileSamples.index(pos.getX() - blockX, pos.getZ() - blockZ)];
                return biome < 0 ? null : samples.biomes.get(biome);
            }
        };
        calculator.prepare(settings.config.biomeBlending);
        tints = new Tints(calculator);
        // Only asked for its cave layer. It isn't part of the map.
        tileChunk = new MapTileChunk(new MapRegion("", "", "", settings.dimension, 0, 0, layer, 0, false, settings.biomes), 0, 0);
    }

    /** @return 64 x 64 colours in the format of Xaero's textures: alpha is the light level, and only 0 without any colour is empty */
    synchronized int[] paint(TileSamples samples, int tileX, int tileZ) {
        this.samples = samples;
        blockX = tileX << 6;
        blockZ = tileZ << 6;
        int[] colours = new int[64 * 64];
        int[] result = new int[4];

        boolean[] isShort = new boolean[samples.looks.size()];
        List<ArrayList<Overlay>> covers = new ArrayList<>();
        for (int i = 0; i < isShort.length; i++) {
            TileSamples.Look look = samples.looks.get(i);
            isShort[i] = settings.config.adjustHeightForShortBlocks && shortBlocks.isShort(look.state());
            ArrayList<Overlay> list = new ArrayList<>();
            for (TileSamples.Cover cover : look.covers()) {
                Overlay overlay = new Overlay(cover.state(), cover.light(), cover.glowing());
                overlay.increaseOpacity(cover.opacity());
                list.add(overlay);
            }
            covers.add(list);
        }

        MapBlock block = new MapBlock();
        for (int chunk = 0; chunk < 16; chunk++) {
            int startX = (chunk & 3) << 4, startZ = (chunk >> 2) << 4;
            MapTile tile = new MapTile("", (blockX + startX) >> 4, (blockZ + startZ) >> 4);
            for (int insideZ = 0; insideZ < 16; insideZ++) {
                for (int insideX = 0; insideX < 16; insideX++) {
                    int x = startX + insideX, z = startZ + insideZ;
                    int i = TileSamples.index(x, z);
                    TileSamples.Look look = samples.looks.get(samples.look[i]);
                    int biome = samples.biome[i];
                    block.prepareForWriting(0);
                    for (Overlay overlay : covers.get(samples.look[i])) block.addOverlay(overlay);
                    block.write(look.state(), samples.height[i], samples.topHeight[i], biome < 0 ? null : samples.biomes.get(biome),
                            look.light(), look.glowing(), options.cave());
                    int height = height(i, isShort);
                    block.setVerticalSlope(slope(height, height(TileSamples.index(x, z - 1), isShort)));
                    block.setDiagonalSlope(slope(height, height(TileSamples.index(x - 1, z - 1), isShort)));
                    block.setSlopeUnknown(false);
                    block.getPixelColour(result, textureColors, settings.world, settings.dimension, settings.blocks, tileChunk, null, null, null,
                            tile, insideX, insideZ, options.caveStart(), options.caveDepth(), pos, settings.biomes, settings.dimensionTypes,
                            settings.red, settings.green, settings.blue, tints, settings.processor, overlays,
                            height, block.getEffectiveTopHeight(isShort[samples.look[i]]), shortBlocks, settings.config);
                    colours[z * 64 + x] = result[3] << 24 | result[0] << 16 | result[1] << 8 | result[2];
                }
            }
        }
        this.samples = null;
        return colours;
    }

    private int height(int index, boolean[] isShort) {
        return samples.height[index] - (isShort[samples.look[index]] ? 1 : 0);
    }

    private static byte slope(int height, int before) {
        return (byte) Math.max(-128, Math.min(height - before, 127));
    }

    /** A new one of the class that Xaero has for this mod loader. */
    private static BlockTextureColorUtils textureColors() {
        try {
            return ClientOnlyServices.PLATFORM.getBlockUtils().getClass().getConstructor().newInstance().getTextureColorUtils();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Xaero's own class makes other threads wait for the client thread. */
    private static final class ShortBlocks extends BlockStateShortShapeCache {
        private final CachedFunction<BlockState, Boolean> known = new CachedFunction<>(state -> {
            if (state.getBlock() instanceof AirBlock || state.getBlock() instanceof LiquidBlock) return false;
            try {
                PlaceholderBlockGetter getter = new PlaceholderBlockGetter();
                getter.setPlaceholderState(state);
                return state.getShape(getter, BlockPos.ZERO).max(Direction.Axis.Y) < 0.25;
            } catch (RuntimeException e) {
                return false;
            }
        });

        @Override
        public boolean isShort(BlockState state) {
            return state != null && known.apply(state);
        }
    }

    /** Asks {@link #textureColors} for the tint index instead of Xaero's own instance. */
    private final class Tints extends BlockTintProvider {
        private final BiomeColorCalculator calculator;
        private final HashSet<BlockState> broken = new HashSet<>();
        private final BlockPos.MutableBlockPos tintPos = new BlockPos.MutableBlockPos();
        private BlockState state;
        private boolean overlay;
        private MapTile tile;
        private int caveLayer;

        Tints(BiomeColorCalculator calculator) {
            super(settings.biomes, calculator, settings.processor, new BrokenBlockTintCache(new HashSet<>()), settings.processor.getMapWriter());
            this.calculator = calculator;
        }

        @Override
        public int getBiomeColor(BlockPos pos, BlockState state, boolean overlay, MapTile tile, int caveLayer, DimensionType dimension) {
            if (broken.contains(state)) return -1;
            this.tintPos.set(pos);
            this.state = state;
            this.overlay = overlay;
            this.tile = tile;
            this.caveLayer = caveLayer;
            int tint = textureColors.getBlockTintIndex(state);
            if (tint == -1) return -1;
            try {
                BlockTintSource source = state.getBlock() instanceof LiquidBlock
                        ? Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state.getFluidState()).tintSource()
                        : Minecraft.getInstance().getBlockColors().getTintSource(state, tint);
                return source == null ? -1 : source.colorInWorld(state, this, pos);
            } catch (Throwable t) {
                broken.add(state);
                return -1;
            }
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            tintPos.set(pos);
            return calculator.getBiomeColor(resolver, overlay, tintPos, tile, caveLayer, settings.biomes, settings.processor);
        }

        @Override public int getMinY() { return tintPos.getY() >> 4 << 4; }
        @Override public BlockState getBlockState(BlockPos pos) { return state; }
        @Override public FluidState getFluidState(BlockPos pos) { return state == null ? null : state.getFluidState(); }
    }
}
