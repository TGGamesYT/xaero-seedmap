package dev.tggamesyt.xaeroseedmap.terrain;

import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.level.ChunkPos;

/**
 * Generated tiles on disk, so that they only have to be generated once. One file has 8 x 8 tiles: first the position
 * and length of each, then the data.
 */
final class TileStore implements Closeable {
    private static final int HEADER = 64 * 8;
    private static final int OPEN_FILES = 32;

    private final Path directory;
    private final LinkedHashMap<Long, Region> regions = new LinkedHashMap<>(16, 0.75f, true);
    private boolean failed;

    private static final class Region {
        RandomAccessFile file;
        final int[] position = new int[64];
        final int[] length = new int[64];
    }

    TileStore(Path directory) {
        this.directory = directory;
    }

    private static int slot(int tileX, int tileZ) {
        return (tileX & 7) << 3 | tileZ & 7;
    }

    private Region region(int tileX, int tileZ, boolean create) throws IOException {
        long key = ChunkPos.asLong(tileX >> 3, tileZ >> 3);
        Region region = regions.get(key);
        if (region != null && (region.file != null || !create)) return region;
        region = new Region();
        Path path = directory.resolve((tileX >> 3) + "." + (tileZ >> 3) + ".tiles");
        boolean exists = Files.exists(path);
        if (exists || create) {
            Files.createDirectories(directory);
            region.file = new RandomAccessFile(path.toFile(), "rw");
            if (region.file.length() < HEADER) {
                region.file.setLength(HEADER);
            } else {
                byte[] header = new byte[HEADER];
                region.file.readFully(header);
                java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(header);
                for (int i = 0; i < 64; i++) {
                    region.position[i] = buffer.getInt();
                    region.length[i] = buffer.getInt();
                }
            }
        }
        regions.put(key, region);
        if (regions.size() > OPEN_FILES * 32 || region.file != null && openFiles() > OPEN_FILES) closeOldest(region);
        return region;
    }

    private int openFiles() {
        int count = 0;
        for (Region region : regions.values()) if (region.file != null) count++;
        return count;
    }

    private void closeOldest(Region except) throws IOException {
        var iterator = regions.values().iterator();
        while (iterator.hasNext()) {
            Region region = iterator.next();
            if (region == except) continue;
            if (region.file == null && regions.size() <= OPEN_FILES * 32) continue;
            iterator.remove();
            if (region.file != null) {
                region.file.close();
                return;
            }
        }
    }

    synchronized boolean has(int tileX, int tileZ) {
        if (failed) return false;
        try {
            return region(tileX, tileZ, false).length[slot(tileX, tileZ)] > 0;
        } catch (IOException e) {
            fail(e);
            return false;
        }
    }

    /** @param variant which of the {@link TileSampler.Group} the tile was saved with */
    TileSamples load(int tileX, int tileZ, int variant) {
        byte[] data;
        synchronized (this) {
            if (failed) return null;
            try {
                Region region = region(tileX, tileZ, false);
                int slot = slot(tileX, tileZ);
                if (region.length[slot] <= 0) return null;
                data = new byte[region.length[slot]];
                region.file.seek(region.position[slot]);
                region.file.readFully(data);
            } catch (IOException e) {
                fail(e);
                return null;
            }
        }
        try {
            return TileSamples.read(data, variant);
        } catch (IOException | RuntimeException e) {
            XaeroSeedMap.LOGGER.warn("Tile {}, {} in {} is damaged and will be generated again", tileX, tileZ, directory);
            forget(tileX, tileZ);
            return null;
        }
    }

    private synchronized void forget(int tileX, int tileZ) {
        writeEntry(tileX, tileZ, 0, 0);
    }

    void save(int tileX, int tileZ, TileSamples[] variants) {
        try {
            byte[] data = TileSamples.write(variants);
            synchronized (this) {
                if (failed) return;
                Region region = region(tileX, tileZ, true);
                int position = (int) region.file.length();
                region.file.seek(position);
                region.file.write(data);
                writeEntry(tileX, tileZ, position, data.length);
            }
        } catch (IOException e) {
            fail(e);
        }
    }

    private void writeEntry(int tileX, int tileZ, int position, int length) {
        try {
            Region region = region(tileX, tileZ, true);
            int slot = slot(tileX, tileZ);
            region.position[slot] = position;
            region.length[slot] = length;
            region.file.seek(slot * 8L);
            region.file.writeLong((long) position << 32 | length);
        } catch (IOException e) {
            fail(e);
        }
    }

    private synchronized void fail(IOException e) {
        if (!failed) XaeroSeedMap.LOGGER.error("Can't use the saved map in {}", directory, e);
        failed = true;
    }

    @Override
    public synchronized void close() {
        failed = true;
        for (Region region : regions.values()) {
            try {
                if (region.file != null) region.file.close();
            } catch (IOException e) {
                XaeroSeedMap.LOGGER.warn("Could not close a file in {}", directory, e);
            }
        }
        regions.clear();
    }
}
