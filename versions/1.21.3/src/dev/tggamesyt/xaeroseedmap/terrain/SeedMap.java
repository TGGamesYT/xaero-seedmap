package dev.tggamesyt.xaeroseedmap.terrain;

import xaero.map.config.primary.option.WorldMapPrimaryClientConfigOptions;
import xaero.map.common.config.option.WorldMapProfiledConfigOptions;
import xaero.lib.client.config.ClientConfigManager;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import dev.tggamesyt.xaeroseedmap.gen.ChunkArea;
import dev.tggamesyt.xaeroseedmap.gen.SeedGenerator;
import dev.tggamesyt.xaeroseedmap.gen.SeedThread;
import dev.tggamesyt.xaeroseedmap.gen.SeedWorld;
import dev.tggamesyt.xaeroseedmap.structure.StructureFinder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import xaero.map.MapProcessor;
import xaero.map.WorldMap;
import xaero.map.world.MapDimension;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Everything that is known about the world being played in from its seed. */
public final class SeedMap {
    private static final int KEPT_LAYERS = 6;
    private static final Path DIRECTORY = Minecraft.getInstance().gameDirectory.toPath().resolve("xaeroseedmap");
    private static SeedMap current;

    /** What the map depends on. Another one means starting over. */
    private record Source(String world, long seed, String preset) {}

    /** Xaero's settings that change the look of the map. */
    private record LayerKey(ResourceKey<Level> dimension, TileSampler.Options options, int colours, int reloads, boolean blending) {}

    private final Source source;
    private final Map<LayerKey, TileLayer> layers = new HashMap<>();
    private final Map<Path, TileStore> stores = new HashMap<>();
    private final Map<ResourceKey<Level>, StructureFinder> structures = new HashMap<>();
    private final List<Thread> threads = new ArrayList<>();
    private volatile SeedGenerator generator;
    private volatile TileLayer active;
    private volatile StructureFinder activeStructures;
    private volatile boolean closed;

    private SeedMap(Source source, MinecraftServer running) {
        this.source = source;
        Thread starter = new Thread(() -> start(running), "Seed Map Start");
        starter.setDaemon(true);
        starter.start();
    }

    /** The seed of the current world, or null if it isn't known. */
    public static Long seed() {
        SeedConfig.WorldSeed set = SeedConfig.get().current();
        if (set.seed != null) return set.seed;
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        return server == null || server.overworld() == null ? null : (Long) server.overworld().getSeed();
    }

    /** To be called every tick. Starts and stops the map as needed. */
    public static void tick() {
        String world = Minecraft.getInstance().level == null ? null : SeedConfig.currentWorld();
        Long seed = world == null ? null : seed();
        Source wanted = seed == null ? null : new Source(world, seed, Objects.requireNonNullElse(SeedConfig.get().current().type, "minecraft:normal"));
        if (current != null && !current.source.equals(wanted)) {
            current.close();
            current = null;
        }
        if (current == null && wanted != null) current = new SeedMap(wanted, Minecraft.getInstance().getSingleplayerServer());
    }

    /** null if there is no seed or the generator isn't ready yet */
    public static SeedMap get() {
        return current == null || current.generator == null ? null : current;
    }

    private void start(MinecraftServer running) {
        try {
            long start = System.nanoTime();
            SeedGenerator created = new SeedGenerator(source.seed, running,
                    ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.parse(source.preset)));
            synchronized (this) {
                if (closed) {
                    created.close();
                    return;
                }
                generator = created;
                int count = SeedConfig.get().threads;
                // half of them only work while the world map is open
                if (count <= 0) count = Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 2, 8));
                for (int i = 0; i < count; i++) {
                    int number = i;
                    thread("Seed Map " + i, () -> {
                        ChunkArea[] last = new ChunkArea[1];
                        while (!closed) {
                            TileLayer layer = active;
                            StructureFinder finder = activeStructures;
                            boolean busy = number > 0 && layer != null && layer.isFar() && finder != null && finder.work()
                                    || layer != null && layer.work(number, last) || finder != null && finder.work();
                            if (!busy) Thread.sleep(50);
                        }
                    });
                }
                thread("Seed Map Structures", () -> {
                    while (!closed) {
                        StructureFinder finder = activeStructures;
                        if (finder == null || !finder.work()) Thread.sleep(50);
                    }
                });
            }
            XaeroSeedMap.LOGGER.info("Map of seed {} is ready after {} ms", source.seed, (System.nanoTime() - start) / 1_000_000);
        } catch (Throwable t) {
            XaeroSeedMap.LOGGER.error("Could not start the world generator for seed {}", source.seed, t);
        }
    }

    private interface Work {
        void run() throws InterruptedException;
    }

    private void thread(String name, Work work) {
        Thread thread = new SeedThread(() -> {
            try {
                work.run();
            } catch (InterruptedException ignored) {
            } catch (Throwable t) {
                XaeroSeedMap.LOGGER.error("{} stopped", name, t);
            }
        }, name, generator.tags);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        threads.add(thread);
        thread.start();
    }

    private void close() {
        synchronized (this) {
            closed = true;
        }
        layers.values().forEach(TileLayer::close);
        layers.clear();
        if (generator == null) return;
        // the generator can only go after the last thread is done with it
        Thread closer = new Thread(() -> {
            try {
                for (Thread thread : threads) thread.join();
            } catch (InterruptedException ignored) {
            }
            stores.values().forEach(TileStore::close);
            BiomePalette.get().save();
            generator.close();
        }, "Seed Map Stop");
        closer.start();
    }

    /** The map that belongs to what Xaero's map shows right now, or null if there is none. */
    public TileLayer layer(MapProcessor processor) {
        MapDimension dimension = processor.getMapWorld() == null ? null : processor.getMapWorld().getCurrentDimension();
        if (dimension == null || processor.getWorld() == null || processor.worldBiomeRegistry == null) return null;
        int caveLayer = processor.getCurrentCaveLayer();
        int caveStart = caveLayer == Integer.MAX_VALUE ? Integer.MAX_VALUE
                : dimension.getLayeredMapRegions().getLayer(caveLayer).getCaveStart();
        ClientConfigManager config = WorldMap.INSTANCE.getConfigs().getClientConfigManager();
        var options = new TileSampler.Options(caveStart, caveStart == Integer.MAX_VALUE ? 0 : config.getEffective(WorldMapProfiledConfigOptions.CAVE_MODE_DEPTH),
                config.getEffective(WorldMapProfiledConfigOptions.FLOWERS), processor.getMapWorld().isIgnoreHeightmaps());
        TilePainter.Settings settings = new TilePainter.Settings(processor, dimension);
        LayerKey key = new LayerKey(dimension.getDimId(), options, WorldMap.settings.getRegionCacheHashCode(),
                config.getPrimaryConfigManager().getEffective(WorldMapPrimaryClientConfigOptions.RELOAD_VIEWED_VERSION), settings.config.biomeBlending);
        TileLayer layer = layers.get(key);
        if (layer == null) {
            SeedWorld world = generator.world(key.dimension);
            if (world == null) return null;
            TileSampler.Group group = TileSampler.Group.of(options, world);
            TileStore store = stores.computeIfAbsent(directory(key.dimension).resolve(group.name()), TileStore::new);
            layer = new TileLayer(world, options, group, settings, store);
            layers.put(key, layer);
            if (layers.size() > KEPT_LAYERS) {
                TileLayer newLayer = layer;
                layers.entrySet().stream().filter(entry -> entry.getValue() != newLayer)
                        .min(Map.Entry.comparingByValue((a, b) -> Long.compare(a.lastUsed, b.lastUsed))).ifPresent(entry -> {
                            entry.getValue().close();
                            layers.remove(entry.getKey());
                        });
            }
        }
        Player player = Minecraft.getInstance().player;
        if (player != null && player.level().dimension() == key.dimension) layer.world.centre = player.chunkPosition();
        layer.lastUsed = System.nanoTime();
        if (active != layer) layer.replace(active);
        active = layer;
        return layer;
    }

    /** The structures of a dimension, or null if it can't be generated. */
    public StructureFinder structures(ResourceKey<Level> dimension) {
        StructureFinder finder = structures.computeIfAbsent(dimension, key -> {
            SeedWorld world = generator.world(key);
            return world == null ? null : new StructureFinder(world);
        });
        activeStructures = finder;
        return finder;
    }

    private Path directory(ResourceKey<Level> dimension) {
        return DIRECTORY.resolve(generator.id).resolve(dimension.location().toString().replace(':', '_').replace('/', '_'));
    }
}
