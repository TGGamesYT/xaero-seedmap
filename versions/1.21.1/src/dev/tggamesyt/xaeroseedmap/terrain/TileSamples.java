package dev.tggamesyt.xaeroseedmap.terrain;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What Xaero's World Map would save about each block column of a map tile (64 x 64 blocks), including the columns
 * right next to it, as slopes and blended biome colours depend on those.
 */
public final class TileSamples {
    public static final int WIDTH = 66;
    private static final int COLUMNS = WIDTH * WIDTH;
    private static final int FORMAT = 2;

    /** A translucent block above the ground, such as water. */
    public record Cover(BlockState state, byte light, boolean glowing, byte opacity) {}

    /** Everything about a column apart from heights and biome. Few different ones are in one tile. */
    public record Look(BlockState state, byte light, boolean glowing, List<Cover> covers) {
        /** The same under the open sky. */
        Look lit() {
            return new Look(state, (byte) 15, glowing, covers.stream().map(cover -> new Cover(cover.state, (byte) 15, cover.glowing, cover.opacity)).toList());
        }
    }

    public final List<Look> looks;
    public final List<ResourceKey<Biome>> biomes;
    public final short[] look = new short[COLUMNS];
    public final short[] biome = new short[COLUMNS];
    public final short[] height = new short[COLUMNS];
    public final short[] topHeight = new short[COLUMNS];
    private final Map<Look, Short> lookIds;
    private final Map<ResourceKey<Biome>, Short> biomeIds;

    public TileSamples() {
        looks = new ArrayList<>();
        biomes = new ArrayList<>();
        lookIds = new HashMap<>();
        biomeIds = new HashMap<>();
    }

    /** Another variant of the same tile. Looks and biomes are shared between them. */
    TileSamples(TileSamples first) {
        looks = first.looks;
        biomes = first.biomes;
        lookIds = first.lookIds;
        biomeIds = first.biomeIds;
    }

    /** Takes over a column from another variant. */
    void copy(TileSamples from, int i) {
        look[i] = from.look[i];
        biome[i] = from.biome[i];
        height[i] = from.height[i];
        topHeight[i] = from.topHeight[i];
    }

    private boolean same(TileSamples other, int i) {
        return look[i] == other.look[i] && biome[i] == other.biome[i] && height[i] == other.height[i] && topHeight[i] == other.topHeight[i];
    }

    /** x and z from -1 to 64 */
    public static int index(int x, int z) {
        return (z + 1) * WIDTH + x + 1;
    }

    public void set(int x, int z, Look newLook, ResourceKey<Biome> newBiome, int newHeight, int newTopHeight) {
        int i = index(x, z);
        look[i] = lookIds.computeIfAbsent(newLook, key -> {
            looks.add(key);
            return (short) (looks.size() - 1);
        });
        biome[i] = newBiome == null ? -1 : biomeIds.computeIfAbsent(newBiome, key -> {
            biomes.add(key);
            return (short) (biomes.size() - 1);
        });
        height[i] = (short) newHeight;
        topHeight[i] = (short) newTopHeight;
    }

    /** Saves the first variant, and of each other one only the columns that differ from the one before. */
    static byte[] write(TileSamples[] variants) throws IOException {
        TileSamples first = variants[0];
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(8192);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(bytes), 8192))) {
            out.writeByte(FORMAT);
            List<BlockState> states = new ArrayList<>();
            Map<BlockState, Integer> stateIds = new HashMap<>();
            for (Look l : first.looks) {
                addState(l.state, states, stateIds);
                for (Cover cover : l.covers) addState(cover.state, states, stateIds);
            }
            out.writeShort(states.size());
            for (BlockState state : states) out.writeUTF(BlockStateParser.serialize(state));
            out.writeShort(first.biomes.size());
            for (ResourceKey<Biome> key : first.biomes) out.writeUTF(key.location().toString());
            out.writeShort(first.looks.size());
            for (Look l : first.looks) {
                out.writeShort(stateIds.get(l.state));
                out.writeByte(l.light);
                out.writeBoolean(l.glowing);
                out.writeByte(l.covers.size());
                for (Cover cover : l.covers) {
                    out.writeShort(stateIds.get(cover.state));
                    out.writeByte(cover.light);
                    out.writeBoolean(cover.glowing);
                    out.writeByte(cover.opacity);
                }
            }
            write(out, first.look);
            write(out, first.biome);
            // differences are smaller numbers than heights, so they are compressed better
            for (int i = 0; i < COLUMNS; i++) out.writeShort(i == 0 ? first.height[0] : first.height[i] - first.height[i - 1]);
            for (int i = 0; i < COLUMNS; i++) out.writeShort(first.topHeight[i] - first.height[i]);
            for (int v = 1; v < variants.length; v++) {
                TileSamples before = variants[v - 1], now = variants[v];
                int last = 0;
                for (int i = 0; i < COLUMNS; i++) {
                    if (now.same(before, i)) continue;
                    out.writeShort(i - last + 1);
                    last = i;
                    out.writeShort(now.look[i]);
                    out.writeShort(now.biome[i]);
                    out.writeShort(now.height[i]);
                    out.writeShort(now.topHeight[i] - now.height[i]);
                }
                out.writeShort(0);
            }
        }
        return bytes.toByteArray();
    }

    private static void addState(BlockState state, List<BlockState> states, Map<BlockState, Integer> ids) {
        if (ids.putIfAbsent(state, states.size()) == null) states.add(state);
    }

    private static void write(DataOutputStream out, short[] values) throws IOException {
        for (short value : values) out.writeShort(value);
    }

    static TileSamples read(byte[] data, int variant) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(data)), 8192))) {
            if (in.readByte() != FORMAT) throw new IOException("Unknown format");
            TileSamples samples = new TileSamples();
            BlockState[] states = new BlockState[in.readShort()];
            for (int i = 0; i < states.length; i++) {
                try {
                    states[i] = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), in.readUTF(), false).blockState();
                } catch (CommandSyntaxException e) {
                    throw new IOException(e);
                }
            }
            int biomeCount = in.readShort();
            for (int i = 0; i < biomeCount; i++) samples.biomes.add(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(in.readUTF())));
            int lookCount = in.readShort();
            for (int i = 0; i < lookCount; i++) {
                BlockState state = states[in.readShort()];
                byte light = in.readByte();
                boolean glowing = in.readBoolean();
                Cover[] covers = new Cover[in.readByte()];
                for (int j = 0; j < covers.length; j++) {
                    covers[j] = new Cover(states[in.readShort()], in.readByte(), in.readBoolean(), in.readByte());
                }
                samples.looks.add(new Look(state, light, glowing, List.of(covers)));
            }
            for (int i = 0; i < COLUMNS; i++) samples.look[i] = in.readShort();
            for (int i = 0; i < COLUMNS; i++) samples.biome[i] = in.readShort();
            for (int i = 0; i < COLUMNS; i++) samples.height[i] = (short) (in.readShort() + (i == 0 ? 0 : samples.height[i - 1]));
            for (int i = 0; i < COLUMNS; i++) samples.topHeight[i] = (short) (in.readShort() + samples.height[i]);
            for (int v = 1; v <= variant; v++) {
                int i = 0;
                for (int step; (step = in.readShort()) != 0; ) {
                    i += step - 1;
                    samples.look[i] = in.readShort();
                    samples.biome[i] = in.readShort();
                    samples.height[i] = in.readShort();
                    samples.topHeight[i] = (short) (in.readShort() + samples.height[i]);
                }
            }
            return samples;
        }
    }
}
