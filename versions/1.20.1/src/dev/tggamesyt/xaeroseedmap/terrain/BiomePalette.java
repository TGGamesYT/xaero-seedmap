package dev.tggamesyt.xaeroseedmap.terrain;

import net.minecraft.client.Minecraft;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What is seen from above in each biome, and how often. The preview of far away terrain is coloured with it. The mod
 * comes with this for the game's own biomes, and learns it for others from the terrain it generates.
 */
public final class BiomePalette {
    private static final Gson GSON = new GsonBuilder().create();
    private static final Path FILE = Minecraft.getInstance().gameDirectory.toPath().resolve("xaeroseedmap/biomes.json");
    private static final int MOST = 24;
    private static final int ENOUGH = 200_000;
    private static BiomePalette instance;

    public static final class Entry {
        String block;
        int light;
        boolean glowing;
        /** block, light, glowing, opacity */
        List<Object[]> covers;
        int count;
    }

    private final Map<String, List<Entry>> known = new TreeMap<>();
    /** The ones in {@link #FILE} */
    private final Map<String, List<Entry>> saved = new TreeMap<>();
    private final Map<String, Map<TileSamples.Look, int[]>> learned = new HashMap<>();
    private int changes;

    public static synchronized BiomePalette get() {
        if (instance == null) {
            instance = new BiomePalette();
            try (InputStream in = BiomePalette.class.getResourceAsStream("/assets/xaeroseedmap/biomes.json")) {
                if (in != null) instance.known.putAll(read(new InputStreamReader(in, StandardCharsets.UTF_8)));
            } catch (IOException | RuntimeException e) {
                XaeroSeedMap.LOGGER.error("Could not read the colours of biomes", e);
            }
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE)) {
                    instance.saved.putAll(read(reader));
                    instance.saved.forEach(instance.known::putIfAbsent);
                } catch (IOException | RuntimeException e) {
                    XaeroSeedMap.LOGGER.error("Could not read {}", FILE, e);
                }
            }
        }
        return instance;
    }

    private static Map<String, List<Entry>> read(Reader reader) {
        Map<String, List<Entry>> read = GSON.fromJson(reader, new TypeToken<Map<String, List<Entry>>>() {}.getType());
        return read == null ? Map.of() : read;
    }

    /** @param water whether the surface is below the sea level there */
    static String key(ResourceKey<Biome> biome, boolean water, boolean cave) {
        return biome.location() + (cave ? "/cave" : water ? "/water" : "");
    }

    /** Learns from a generated tile. */
    synchronized void learn(TileSamples samples, int seaLevel, boolean cave) {
        for (int i = 0; i < samples.look.length; i += 7) {
            if (samples.biome[i] < 0) continue;
            TileSamples.Look look = samples.looks.get(samples.look[i]);
            String key = key(samples.biomes.get(samples.biome[i]), samples.height[i] < seaLevel - 1, cave);
            if (known.containsKey(key)) continue;
            Map<TileSamples.Look, int[]> looks = learned.computeIfAbsent(key, k -> new HashMap<>());
            looks.computeIfAbsent(look, k -> new int[1])[0]++;
            changes++;
        }
        if (changes > ENOUGH) save();
    }

    synchronized List<Map.Entry<TileSamples.Look, Integer>> looks(String key) {
        List<Map.Entry<TileSamples.Look, Integer>> result = new ArrayList<>();
        List<Entry> entries = known.get(key);
        if (entries != null) {
            for (Entry entry : entries) {
                try {
                    List<TileSamples.Cover> covers = new ArrayList<>();
                    for (Object[] cover : entry.covers) {
                        covers.add(new TileSamples.Cover(block((String) cover[0]), ((Number) cover[1]).byteValue(), (Boolean) cover[2], ((Number) cover[3]).byteValue()));
                    }
                    result.add(Map.entry(new TileSamples.Look(block(entry.block), (byte) entry.light, entry.glowing, covers), entry.count));
                } catch (CommandSyntaxException | RuntimeException e) {
                    XaeroSeedMap.LOGGER.debug("Unknown block in the colours of {}", key, e);
                }
            }
        } else if (learned.containsKey(key)) {
            learned.get(key).forEach((look, count) -> result.add(Map.entry(look, count[0])));
        }
        return result;
    }

    private static BlockState block(String text) throws CommandSyntaxException {
        return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), text, false).blockState();
    }

    public synchronized void save() {
        if (changes == 0) return;
        changes = 0;
        Map<String, List<Entry>> all = new TreeMap<>(saved);
        learned.forEach((key, looks) -> {
            int total = looks.values().stream().mapToInt(count -> count[0]).sum();
            if (total < 500) return;
            List<Entry> entries = new ArrayList<>();
            looks.entrySet().stream().sorted(Comparator.comparingInt(entry -> -entry.getValue()[0])).limit(MOST).forEach(entry -> {
                TileSamples.Look look = entry.getKey();
                Entry e = new Entry();
                e.block = BlockStateParser.serialize(look.state());
                e.light = look.light();
                e.glowing = look.glowing();
                e.covers = new ArrayList<>();
                for (TileSamples.Cover cover : look.covers()) {
                    e.covers.add(new Object[]{BlockStateParser.serialize(cover.state()), cover.light(), cover.glowing(), cover.opacity()});
                }
                e.count = entry.getValue()[0];
                entries.add(e);
            });
            all.put(key, entries);
        });
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(all, writer);
            }
        } catch (IOException e) {
            XaeroSeedMap.LOGGER.error("Could not save {}", FILE, e);
        }
    }
}
