package dev.tggamesyt.xaeroseedmap.terrain;

import com.mojang.blaze3d.textures.GpuTexture;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import dev.tggamesyt.xaeroseedmap.gen.ChunkArea;
import dev.tggamesyt.xaeroseedmap.gen.SeedWorld;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.ToLongFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;

/**
 * The generated map of one dimension at one cave layer with one set of map settings. It has three parts: a very rough
 * overview that is there before the map is moved to a place, previews of 512 x 512 blocks, and above them tiles of
 * 64 x 64 blocks. Those are first drafted without trees and structures. Like Xaero's own, the textures have 64 x 64 pixels
 * and show 1, 2, 4 or 8 blocks per pixel.
 */
public final class TileLayer {
    private static final int LEVELS = 4;
    /** Nanoseconds per frame */
    private static final long UPLOAD_TIME = 3_000_000;
    /** So many tiles nearest to the middle of the map keep their colours in memory: at 1, 2, 4 and 8 blocks per pixel */
    private static final int[] KEPT = {1200, 4000, 40000, 40000};
    /** Each for tiles, previews and the overview. Only what wasn't looked at for the longest time is dropped. */
    private static final int KEPT_TEXTURES = 3000;
    /** Blocks around the visible part that the overview has at least. */
    private static final int OVERVIEW_MARGIN = 8192;
    private static final int KEPT_AREAS = (int) Math.max(2, Math.min(Runtime.getRuntime().maxMemory() >> 29, 8));
    /** Blocks around the visible part of the map that are generated as well. */
    private static final int MARGIN = 192;
    /** The same, in addition, for the minimap, so that there is something to see when the player moves. */
    private static final int MINIMAP_MARGIN = 320;

    /** Draws a texture on the map. */
    public interface Quads {
        void draw(GpuTexture texture, int blockX, int blockZ, int size);
    }

    /** The part of the map that is looked at, in blocks. */
    private record View(int centreX, int centreZ, int minX, int minZ, int maxX, int maxZ, int level, long time) {
        View grow(int x, int z) {
            return new View(centreX, centreZ, minX - x, minZ - z, maxX + x, maxZ + z, level, time);
        }

        boolean isOver(int x, int z, int size) {
            return x <= maxX && z <= maxZ && x + size > minX && z + size > minZ;
        }
    }

    /** @param ids for {@link TileSamples#index} */
    private record Biomes(short[] ids, List<ResourceKey<Biome>> names) {}

    private static final class Tile {
        final int x, z;
        /** Colours for each texture level. Single ones are dropped if there are too many tiles. */
        final int[][] levels = new int[LEVELS][];
        /** The biome of each block. Only kept as long as the colours of each block. */
        volatile Biomes biomes;
        /** Whether it shows the ground and guessed trees. */
        volatile boolean draft;
        /** Whether it is exact. */
        volatile boolean ready;
        /** Drawing needs a level that was dropped. */
        volatile boolean reload;
        boolean counted;

        Tile(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private static final class LevelTexture {
        final MapTexture texture = new MapTexture(true);
        final Queue<Tile> pending = new ArrayDeque<>();
    }

    private static final class PreviewTile {
        final int x, z;
        /** 0 = nothing, 1 = rough, 2 = fine */
        volatile int stage;
        volatile boolean busy;
        MapTexture texture;

        PreviewTile(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    /** @param shift blocks along the side of a tile as a power of two */
    private record Previews(int shift, Map<Long, PreviewTile> tiles) {
        Previews(int shift) {
            this(shift, new ConcurrentHashMap<>());
        }
    }

    final SeedWorld world;
    final TileSampler.Options options;
    private final TilePainter.Settings settings;
    private final TileSampler.Group group;
    private final int variant;
    private final TileStore store;
    private final Preview preview;
    private volatile View view;
    private volatile boolean closed;
    public long lastUsed;

    // for all threads
    private final Map<Long, Tile> tiles = new ConcurrentHashMap<>();
    private final Previews overview = new Previews(12), previews = new Previews(9);
    private final Queue<Tile> finished = new ConcurrentLinkedQueue<>();
    private record PaintedPreview(Previews all, PreviewTile tile, int[] colours) {}
    private final Queue<PaintedPreview> finishedPreviews = new ConcurrentLinkedQueue<>();
    private final Map<Thread, Tools> tools = new ConcurrentHashMap<>();
    // guarded by "this"
    private final Set<Long> busyTiles = new HashSet<>();
    private final Set<ChunkArea> busyAreas = new HashSet<>();
    private final Map<Long, ChunkArea> areas = new HashMap<>();

    // for the client thread
    @SuppressWarnings("unchecked")
    private final Long2ObjectOpenHashMap<LevelTexture>[] textures = new Long2ObjectOpenHashMap[LEVELS];
    /** How many exact tiles there are in each texture. */
    private final Long2IntOpenHashMap[] counts = new Long2IntOpenHashMap[LEVELS];
    private long frame;
    private volatile long lastMain;
    /** Something visible is still empty, which is more important than anything else. */
    private volatile boolean empty;
    /** The same place seen from another height. Drawn until this layer has caught up, or the map would flicker. */
    private TileLayer before;
    private long beforeUntil;

    /** What a thread needs for itself. */
    private record Tools(TileSampler sampler, TilePainter painter, Trees trees) {}

    /** To be called on the client thread. */
    TileLayer(SeedWorld world, TileSampler.Options options, TileSampler.Group group, TilePainter.Settings settings, TileStore store) {
        this.world = world;
        this.options = options;
        this.settings = settings;
        this.group = group;
        this.variant = group.indexOf(options);
        this.store = store;
        this.preview = new Preview(world, options);
        for (int i = 0; i < LEVELS; i++) {
            textures[i] = new Long2ObjectOpenHashMap<>();
            counts[i] = new Long2IntOpenHashMap();
        }
    }

    // ---- client thread ----

    /**
     * Draws the visible part and tells the other threads to work on it.
     * @param main whether this is the world map, which comes before the minimap
     * @param level blocks per pixel as a power of two
     */
    public void draw(boolean main, int centreX, int centreZ, int minX, int minZ, int maxX, int maxZ, int level, Quads quads) {
        long now = System.currentTimeMillis();
        if (main) {
            view = new View(centreX, centreZ, minX, minZ, maxX, maxZ, level, now);
            lastMain = now;
        } else if (now - lastMain > 1000) {
            view = new View(centreX, centreZ, minX - MINIMAP_MARGIN, minZ - MINIMAP_MARGIN, maxX + MINIMAP_MARGIN, maxZ + MINIMAP_MARGIN, level, now);
        }
        frame++;
        receive();
        long deadline = System.nanoTime() + UPLOAD_TIME;

        boolean anyEmpty = false;
        LongOpenHashSet uncovered = new LongOpenHashSet();
        List<PreviewTile> visible = new ArrayList<>();
        for (int x = minX >> 9; x <= maxX >> 9; x++) {
            for (int z = minZ >> 9; z <= maxZ >> 9; z++) {
                if (counts[3].get(ChunkPos.asLong(x, z)) == 64 && hasAll(level, x, z)) continue;
                PreviewTile tile = previews.tiles.get(ChunkPos.asLong(x, z));
                if (tile == null || tile.stage == 0) anyEmpty = true;
                if (tile == null || tile.texture == null) uncovered.add(ChunkPos.asLong(x >> 3, z >> 3));
                else visible.add(tile);
            }
        }
        for (long key : uncovered) {
            PreviewTile tile = overview.tiles.get(key);
            if (tile != null && tile.texture != null) draw(tile, 12, quads);
        }
        for (PreviewTile tile : visible) draw(tile, 9, quads);
        // while tiles are read again, show them as they look from further away
        for (int x = minX >> 9; level < 3 && x <= maxX >> 9; x++) {
            for (int z = minZ >> 9; z <= maxZ >> 9; z++) if (isLoading(level, x, z)) drawTiles(3, x, z, deadline, quads);
        }
        empty = anyEmpty;

        if (before != null) {
            if (before.closed || now > beforeUntil || hasTiles(minX >> 6, minZ >> 6, maxX >> 6, maxZ >> 6)) before = null;
            else before.drawTiles(minX, minZ, maxX, maxZ, level, deadline, quads);
        }
        drawTiles(minX, minZ, maxX, maxZ, level, deadline, quads);
        if (frame % 100 == 0) tidy();
    }

    private void draw(PreviewTile tile, int shift, Quads quads) {
        tile.texture.lastUsed = frame;
        quads.draw(tile.texture.texture, tile.x << shift, tile.z << shift, 1 << shift);
    }

    /** The biome that is seen on the map at a block, or null if there is none. */
    public ResourceKey<Biome> biome(int x, int z) {
        Tile tile = tiles.get(ChunkPos.asLong(x >> 6, z >> 6));
        Biomes biomes = tile == null ? null : tile.biomes;
        if (biomes == null) return preview.biome(x, z);
        short id = biomes.ids[TileSamples.index(x & 63, z & 63)];
        return id < 0 ? null : biomes.names.get(id);
    }

    void replace(TileLayer other) {
        if (other == this || other == null || other.closed || other.world != world || options.cave() != other.options.cave()) return;
        before = other;
        beforeUntil = System.currentTimeMillis() + 3000;
        other.before = null;
    }

    private boolean hasTiles(int minX, int minZ, int maxX, int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) if (counts[0].get(ChunkPos.asLong(x, z)) == 0) return false;
        }
        return true;
    }

    private void drawTiles(int minX, int minZ, int maxX, int maxZ, int level, long deadline, Quads quads) {
        int shift = 6 + level;
        for (int x = minX >> shift; x <= maxX >> shift; x++) {
            for (int z = minZ >> shift; z <= maxZ >> shift; z++) drawTiles(level, x, z, deadline, quads);
        }
    }

    /** Draws one texture of tiles, if there are any. */
    private void drawTiles(int level, int x, int z, long deadline, Quads quads) {
        long key = ChunkPos.asLong(x, z);
        if (counts[level].get(key) == 0) return;
        LevelTexture texture = textures[level].get(key);
        if (texture == null) {
            if (System.nanoTime() > deadline) return;
            texture = new LevelTexture();
            textures[level].put(key, texture);
            for (int i = 0; i < 1 << level; i++) {
                for (int j = 0; j < 1 << level; j++) {
                    Tile tile = tiles.get(ChunkPos.asLong((x << level) + i, (z << level) + j));
                    if (tile != null && tile.counted) texture.pending.add(tile);
                }
            }
        }
        upload(texture, level, deadline);
        texture.texture.lastUsed = frame;
        quads.draw(texture.texture.texture, x << 6 + level, z << 6 + level, 64 << level);
    }

    /** Whether there are finished tiles over this preview that can't be drawn yet. */
    private boolean isLoading(int level, int previewX, int previewZ) {
        int count = 8 >> level;
        for (int x = previewX * count; x < (previewX + 1) * count; x++) {
            for (int z = previewZ * count; z < (previewZ + 1) * count; z++) {
                long key = ChunkPos.asLong(x, z);
                if (counts[level].get(key) == 0) continue;
                LevelTexture texture = textures[level].get(key);
                if (texture == null || !texture.pending.isEmpty()) return true;
            }
        }
        return false;
    }

    /** Whether the textures over this preview are complete. */
    private boolean hasAll(int level, int previewX, int previewZ) {
        int count = 8 >> level;
        for (int x = 0; x < count; x++) {
            for (int z = 0; z < count; z++) {
                LevelTexture texture = textures[level].get(ChunkPos.asLong(previewX * count + x, previewZ * count + z));
                if (texture == null || !texture.pending.isEmpty()) return false;
            }
        }
        return true;
    }

    private void upload(LevelTexture texture, int level, long deadline) {
        int size = 64 >> level, mask = (1 << level) - 1;
        for (int i = texture.pending.size(); i > 0 && System.nanoTime() < deadline; i--) {
            Tile tile = texture.pending.remove();
            int[] colours = tile.levels[level];
            if (colours == null) {
                tile.reload = true;
                texture.pending.add(tile);
            } else {
                texture.texture.upload(colours, (tile.x & mask) * size, (tile.z & mask) * size, size);
            }
        }
    }

    /** Takes over what the other threads have finished. */
    private void receive() {
        for (Tile tile; (tile = finished.poll()) != null; ) {
            for (int level = 0; level < LEVELS; level++) {
                long key = ChunkPos.asLong(tile.x >> level, tile.z >> level);
                if (!tile.counted) counts[level].addTo(key, 1);
                LevelTexture texture = textures[level].get(key);
                if (texture != null && !texture.pending.contains(tile)) texture.pending.add(tile);
            }
            tile.counted = true;
        }
        for (PaintedPreview painted; (painted = finishedPreviews.poll()) != null; ) {
            PreviewTile tile = painted.tile;
            if (painted.all.tiles.get(ChunkPos.asLong(tile.x, tile.z)) != tile) continue; // dropped in the meantime
            if (tile.texture == null) tile.texture = new MapTexture(false);
            tile.texture.upload(painted.colours, 0, 0, 64);
            tile.texture.lastUsed = frame;
        }
    }

    /** Frees memory of what is far away. */
    private void tidy() {
        View v = view;
        if (tiles.size() > KEPT[0]) {
            List<Tile> sorted = new ArrayList<>(tiles.values());
            sorted.sort(Comparator.comparingLong(tile -> distance(v, tile.x * 64 + 32, tile.z * 64 + 32)));
            for (int level = 0; level < LEVELS; level++) {
                for (int i = KEPT[level]; i < sorted.size(); i++) sorted.get(i).levels[level] = null;
            }
            for (int i = KEPT[0]; i < sorted.size(); i++) sorted.get(i).biomes = null;
        }
        List<LevelTexture> old = new ArrayList<>();
        for (var map : textures) old.addAll(map.values());
        Set<LevelTexture> dropped = new HashSet<>(oldest(old, texture -> texture.texture.lastUsed));
        for (LevelTexture texture : dropped) texture.texture.close();
        if (!dropped.isEmpty()) for (var map : textures) map.values().removeAll(dropped);
        for (Previews all : List.of(overview, previews)) {
            for (PreviewTile tile : oldest(all.tiles.values(), tile -> tile.texture == null ? frame : tile.texture.lastUsed)) {
                all.tiles.remove(ChunkPos.asLong(tile.x, tile.z));
                tile.texture.close();
            }
        }
    }

    /** What is too much and hasn't been on the screen for the longest time. */
    private <T> List<T> oldest(Collection<T> all, ToLongFunction<T> lastUsed) {
        if (all.size() <= KEPT_TEXTURES) return List.of();
        return all.stream().filter(it -> lastUsed.applyAsLong(it) <= frame - 100).sorted(Comparator.comparingLong(lastUsed)).limit(all.size() - KEPT_TEXTURES).toList();
    }

    void close() {
        closed = true;
        for (var map : textures) {
            for (LevelTexture texture : map.values()) texture.texture.close();
            map.clear();
        }
        for (Previews all : List.of(overview, previews)) {
            for (PreviewTile tile : all.tiles.values()) if (tile.texture != null) tile.texture.close();
            all.tiles.clear();
        }
        tiles.clear();
    }

    // ---- worker threads ----

    private static long distance(View view, int x, int z) {
        long dx = x - view.centreX, dz = z - view.centreZ;
        return dx * dx + dz * dz;
    }

    /**
     * Does the most important piece of work there is. First there should be something everywhere, then it gets better.
     * @param number of the thread. The first one only makes tiles once all previews are there.
     * @return false if there is nothing to do
     */
    boolean work(int number, ChunkArea[] last) {
        View v = view;
        long now = System.currentTimeMillis();
        if (closed || v == null || now - v.time > 1000) return false;
        // the game needs more of the computer if its world is visible
        if (number >= Math.max(1, Runtime.getRuntime().availableProcessors() / 2) && now - lastMain > 1000) return false;
        Tools mine = tools.computeIfAbsent(Thread.currentThread(),
                thread -> new Tools(new TileSampler(settings.processor), new TilePainter(settings, options), new Trees()));
        boolean far = v.level >= 2;
        int width = v.maxX - v.minX, height = v.maxZ - v.minZ;
        return doPreview(overview, v, 1, preview.overviewStep(), mine) || doPreview(previews, v, 1, 4, mine)
                || doPreview(overview, v.grow(Math.max(width, OVERVIEW_MARGIN), Math.max(height, OVERVIEW_MARGIN)), 1, preview.overviewStep(), mine)
                || (far || number == 0) && doPreview(previews, v, 2, 1, mine) || !far && doPreview(previews, v.grow(width / 2, height / 2), 1, 4, mine)
                || doTile(v, mine, last) || doPreview(previews, v, 2, 1, mine) || !far && doTile(v.grow(MARGIN, MARGIN), mine, last);
    }

    /** Whether the map is zoomed out so far that a preview looks almost the same as exact tiles. */
    boolean isFar() {
        View v = view;
        return !empty && v != null && v.level >= 2;
    }

    /** @param step pixels per sample */
    private boolean doPreview(Previews all, View v, int stage, int step, Tools mine) {
        PreviewTile best = null;
        int shift = all.shift, half = 1 << shift - 1;
        synchronized (this) {
            long bestDistance = Long.MAX_VALUE;
            for (int x = v.minX >> shift; x <= v.maxX >> shift; x++) {
                for (int z = v.minZ >> shift; z <= v.maxZ >> shift; z++) {
                    PreviewTile tile = all.tiles.get(ChunkPos.asLong(x, z));
                    if (tile != null && (tile.stage >= stage || tile.busy)) continue;
                    long distance = distance(v, (x << shift) + half, (z << shift) + half);
                    if (distance >= bestDistance) continue;
                    if (tile == null) {
                        tile = new PreviewTile(x, z);
                        all.tiles.put(ChunkPos.asLong(x, z), tile);
                    }
                    best = tile;
                    bestDistance = distance;
                }
            }
            if (best == null) return false;
            best.busy = true;
        }
        try {
            finishedPreviews.add(new PaintedPreview(all, best, preview.paint(best.x, best.z, shift, step, mine.painter)));
        } finally {
            best.stage = stage;
            best.busy = false;
        }
        return true;
    }

    /** The nearest tiles, for choosing one of them. */
    private static final class Nearest {
        long distance = Long.MAX_VALUE;
        int x, z;

        void add(int x, int z, long distance) {
            if (distance >= this.distance) return;
            this.distance = distance;
            this.x = x;
            this.z = z;
        }

        /** Prefers a tile of the area that was worked on last, if it isn't much further, as starting another one takes long. */
        Nearest or(Nearest here) {
            return here.distance != Long.MAX_VALUE && Math.sqrt(here.distance) < Math.sqrt(distance) + 256 ? here : this;
        }
    }

    private boolean doTile(View v, Tools mine, ChunkArea[] last) {
        long limit = SeedConfig.get().distance;
        int minX = Math.max(v.minX, (int) (v.centreX - limit)) >> 6, maxX = Math.min(v.maxX, (int) (v.centreX + limit)) >> 6;
        int minZ = Math.max(v.minZ, (int) (v.centreZ - limit)) >> 6, maxZ = Math.min(v.maxZ, (int) (v.centreZ + limit)) >> 6;
        boolean saved = false, draft = false;
        ChunkArea area = null;
        Nearest chosen;
        long key;
        synchronized (this) {
            Nearest load = new Nearest(), exact = new Nearest(), exactHere = new Nearest(), rough = new Nearest(), roughHere = new Nearest();
            for (int i = minX; i <= maxX; i++) {
                for (int j = minZ; j <= maxZ; j++) {
                    long distance = distance(v, i * 64 + 32, j * 64 + 32);
                    if (distance > limit * limit) continue;
                    long tileKey = ChunkPos.asLong(i, j);
                    Tile tile = tiles.get(tileKey);
                    if (tile != null && tile.ready && !tile.reload || busyTiles.contains(tileKey)) continue;
                    if (store.has(i, j)) {
                        load.add(i, j, distance);
                        continue;
                    }
                    ChunkArea tileArea = areas.get(ChunkPos.asLong(i >> 3, j >> 3));
                    if (tileArea != null && busyAreas.contains(tileArea)) continue;
                    boolean here = tileArea != null && tileArea == last[0];
                    exact.add(i, j, distance);
                    if (here) exactHere.add(i, j, distance);
                    // from far away a preview looks the same
                    if (v.level >= 2 || tile != null && (tile.draft && !tile.reload || tile.ready)) continue;
                    rough.add(i, j, distance);
                    if (here) roughHere.add(i, j, distance);
                }
            }
            if (load.distance != Long.MAX_VALUE) {
                saved = true;
                chosen = load;
            } else if (exact.distance == Long.MAX_VALUE) {
                return false;
            } else {
                // drafts spread faster than exact tiles
                draft = rough.distance != Long.MAX_VALUE && Math.sqrt(rough.distance) < 3 * Math.sqrt(exact.distance) + 256;
                chosen = draft ? rough.or(roughHere) : exact.or(exactHere);
            }
            key = ChunkPos.asLong(chosen.x, chosen.z);
            if (!saved) {
                area = area(chosen.x, chosen.z);
                area.lastUsed = System.nanoTime();
                busyAreas.add(area);
                last[0] = area;
            }
            busyTiles.add(key);
        }

        int x = chosen.x, z = chosen.z;
        Tile tile = tiles.computeIfAbsent(key, k -> new Tile(ChunkPos.getX(k), ChunkPos.getZ(k)));
        try {
            if (area != null) {
                area.stop = () -> {
                    View now = view;
                    return closed || empty || System.currentTimeMillis() - now.time > 1000 || !now.grow(MARGIN, MARGIN).isOver(x * 64, z * 64, 64);
                };
            }
            TileSamples samples = saved ? store.load(x, z, variant) : draft ? draft(area, x, z, mine) : generate(area, x, z, mine);
            if (samples != null) {
                int[] colours = mine.painter.paint(samples, x, z);
                for (int level = 0; level < LEVELS; level++) {
                    tile.levels[level] = colours;
                    colours = halve(colours, 64 >> level);
                }
                tile.biomes = new Biomes(samples.biome, samples.biomes);
                tile.reload = false;
                if (draft) tile.draft = true;
                else tile.ready = true;
                finished.add(tile);
            }
        } catch (ChunkArea.Stopped stopped) {
            // the map was moved, so other tiles are more important now
        } catch (Throwable t) {
            if (closed) return false;
            XaeroSeedMap.LOGGER.error("Could not generate the map at block {}, {}", x * 64, z * 64, t);
            tile.ready = true; // or it would be tried forever
            tile.reload = false;
        } finally {
            synchronized (this) {
                busyTiles.remove(key);
                if (area != null) busyAreas.remove(area);
            }
        }
        return true;
    }

    private TileSamples draft(ChunkArea area, int x, int z, Tools mine) {
        TileSamples[] result = new TileSamples[1];
        area.run(() -> result[0] = mine.sampler.draft(area, x, z, options));
        if (!options.cave()) mine.trees.add(result[0], x, z);
        return result[0];
    }

    private TileSamples generate(ChunkArea area, int x, int z, Tools mine) {
        TileSamples[][] result = new TileSamples[1][];
        area.run(() -> result[0] = mine.sampler.sample(area, x, z, group));
        area.finishTile(x, z);
        store.save(x, z, result[0]);
        // from just below the open sky, caves look like the surface
        if (!options.cave() || options.fullCave() || !world.dimensionType().hasSkyLight()) BiomePalette.get().learn(result[0][variant], world.getSeaLevel(), options.cave());
        return result[0][variant];
    }

    /** The area a tile is in, a new one if its blocks are gone. */
    private ChunkArea area(int tileX, int tileZ) {
        long key = ChunkPos.asLong(tileX >> 3, tileZ >> 3);
        ChunkArea area = areas.get(key);
        if (area == null || !area.canGenerate(tileX, tileZ)) {
            area = new ChunkArea(world, tileX >> 3, tileZ >> 3, group.surfaceOnly());
            areas.put(key, area);
            int kept = tools.size() + KEPT_AREAS;
            while (areas.size() > kept) {
                ChunkArea newArea = area;
                ChunkArea oldest = areas.values().stream().filter(a -> a != newArea && !busyAreas.contains(a))
                        .min(Comparator.comparingLong(a -> a.lastUsed)).orElse(null);
                if (oldest == null) break;
                areas.values().remove(oldest);
            }
        }
        return area;
    }

    /** Averages 2 x 2 pixels each, as the graphics card does for Xaero's zoomed out textures. */
    private static int[] halve(int[] from, int size) {
        int half = size / 2;
        int[] to = new int[half * half];
        for (int z = 0; z < half; z++) {
            for (int x = 0; x < half; x++) {
                int i = 2 * z * size + 2 * x;
                int a = from[i], b = from[i + 1], c = from[i + size], d = from[i + size + 1];
                int result = 0;
                for (int shift = 0; shift < 32; shift += 8) {
                    result |= ((a >>> shift & 255) + (b >>> shift & 255) + (c >>> shift & 255) + (d >>> shift & 255) + 2 >> 2) << shift;
                }
                to[z * half + x] = result;
            }
        }
        return to;
    }

    // ---- for checks ----

    /** The exact colours of a tile, or null if it isn't done. */
    int[] colours(int tileX, int tileZ) {
        Tile tile = tiles.get(ChunkPos.asLong(tileX, tileZ));
        return tile == null || !tile.ready ? null : tile.levels[0];
    }

    String describe() {
        int count = 0;
        for (Tile tile : tiles.values()) if (tile.ready) count++;
        return count + " tiles, " + previews.tiles.size() + " previews, " + areas.size() + " areas";
    }
}
