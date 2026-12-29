package dev.tggamesyt.xaeroseedmap.structure;

import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import java.util.HashSet;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import dev.tggamesyt.xaeroseedmap.gen.SeedWorld;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

/**
 * Finds the structures of a dimension with the game's own code: where it would try to place one, it is asked to
 * really lay it out. So what is shown can't have the wrong biome, height or kind.
 */
public final class StructureFinder {
    /** Structures are looked for in squares of this many chunks. */
    private static final int CELL = 32;
    /** Cells further than this from the middle of the map aren't searched, or zooming out would take forever. */
    private static final int MOST_CELLS = 24;

    private record View(int centreX, int centreZ, int minX, int minZ, int maxX, int maxZ, long time) {}

    private final SeedWorld world;
    private final ChunkGeneratorStructureState calculator;
    private final ChunkGenerator generator;
    /** @param skipped the kinds that were hidden and so weren't searched for */
    private record Cell(List<FoundStructure> found, Set<String> skipped) {}

    private final Map<Long, Cell> cells = new ConcurrentHashMap<>();
    private final Set<Long> busy = new HashSet<>();
    private volatile View view;
    private volatile Set<String> hidden = Set.of();

    public StructureFinder(SeedWorld world) {
        this.world = world;
        calculator = world.getChunkSource().getGeneratorState();
        generator = world.getChunkSource().getGenerator();
    }

    /** Structures in a rectangle of blocks, as far as they have been found. Others there are then searched for. */
    public Collection<FoundStructure> find(int centreX, int centreZ, int minX, int minZ, int maxX, int maxZ) {
        view = new View(centreX >> 9, centreZ >> 9, (minX >> 9) - 1, (minZ >> 9) - 1, (maxX >> 9) + 1, (maxZ >> 9) + 1, System.currentTimeMillis());
        List<FoundStructure> result = new ArrayList<>();
        SeedConfig config = SeedConfig.get();
        if (!config.hidden.equals(hidden)) hidden = Set.copyOf(config.hidden);
        for (int x = view.minX; x <= view.maxX; x++) {
            for (int z = view.minZ; z <= view.maxZ; z++) {
                Cell cell = cells.get(ChunkPos.pack(x, z));
                if (cell == null) continue;
                for (FoundStructure structure : cell.found) {
                    if (config.isShown(structure.type().name())) result.add(structure);
                }
            }
        }
        return result;
    }

    /** Searches the nearest cell that wasn't searched yet for everything that is shown. */
    public boolean work() {
        View v = view;
        if (v == null || System.currentTimeMillis() - v.time > 1000) return false;
        Set<String> skip = hidden;
        long best = 0, bestDistance = Long.MAX_VALUE;
        synchronized (busy) {
            for (int x = Math.max(v.minX, v.centreX - MOST_CELLS); x <= Math.min(v.maxX, v.centreX + MOST_CELLS); x++) {
                for (int z = Math.max(v.minZ, v.centreZ - MOST_CELLS); z <= Math.min(v.maxZ, v.centreZ + MOST_CELLS); z++) {
                    long distance = (long) (x - v.centreX) * (x - v.centreX) + (long) (z - v.centreZ) * (z - v.centreZ);
                    if (distance >= bestDistance) continue;
                    Cell cell = cells.get(ChunkPos.pack(x, z));
                    if (cell != null && skip.containsAll(cell.skipped) || busy.contains(ChunkPos.pack(x, z))) continue;
                    best = ChunkPos.pack(x, z);
                    bestDistance = distance;
                }
            }
            if (bestDistance == Long.MAX_VALUE) return false;
            busy.add(best);
        }
        try {
            Cell before = cells.get(best);
            Set<String> skipped = new HashSet<>(skip);
            List<FoundStructure> found = new ArrayList<>();
            if (before != null) {
                skipped.retainAll(before.skipped);
                found.addAll(before.found);
            }
            found.addAll(search(ChunkPos.getX(best), ChunkPos.getZ(best), skip, before == null ? null : before.skipped));
            cells.put(best, new Cell(found, skipped));
        } finally {
            synchronized (busy) {
                busy.remove(best);
            }
        }
        return true;
    }

    /**
     * All structures that start in a cell, except for the kinds to skip.
     * @param only if not null, others were already searched for
     */
    public List<FoundStructure> search(int cellX, int cellZ, Set<String> skip, Set<String> only) {
        List<FoundStructure> found = new ArrayList<>();
        int minX = cellX * CELL, minZ = cellZ * CELL, maxX = minX + CELL - 1, maxZ = minZ + CELL - 1;
        for (Holder<StructureSet> set : calculator.possibleStructureSets()) {
            if (isIn(set.value(), skip) || only != null && !isIn(set.value(), only)) continue;
            try {
                StructurePlacement placement = set.value().placement();
                if (placement instanceof RandomSpreadStructurePlacement spread) {
                    int spacing = spread.spacing();
                    for (int x = Math.floorDiv(minX, spacing); x <= Math.floorDiv(maxX, spacing); x++) {
                        for (int z = Math.floorDiv(minZ, spacing); z <= Math.floorDiv(maxZ, spacing); z++) {
                            ChunkPos start = spread.getPotentialStructureChunk(calculator.getLevelSeed(), x * spacing, z * spacing);
                            if (start.x() < minX || start.z() < minZ || start.x() > maxX || start.z() > maxZ) continue;
                            addStart(set.value(), start, found);
                        }
                    }
                } else if (placement instanceof ConcentricRingsStructurePlacement rings) {
                    List<ChunkPos> positions = calculator.getRingPositionsFor(rings);
                    if (positions == null) continue;
                    for (ChunkPos start : positions) {
                        if (start.x() < minX || start.z() < minZ || start.x() > maxX || start.z() > maxZ) continue;
                        addStart(set.value(), start, found);
                    }
                } else {
                    // some mod's own kind of placement, which has to be tried chunk by chunk
                    for (int x = minX; x <= maxX; x++)
                        for (int z = minZ; z <= maxZ; z++) addStart(set.value(), new ChunkPos(x, z), found);
                }
            } catch (RuntimeException e) {
                XaeroSeedMap.LOGGER.error("Could not find structures of {}", set.getRegisteredName(), e);
            }
        }
        return found;
    }

    private static boolean isIn(StructureSet set, Set<String> kinds) {
        return set.structures().stream().allMatch(entry -> kinds.contains(StructureType.of(entry.structure()).name()));
    }

    /** The same choice as in {@link ChunkGenerator#createStructures}. */
    private void addStart(StructureSet set, ChunkPos pos, List<FoundStructure> found) {
        if (!set.placement().isStructureChunk(calculator, pos.x(), pos.z())) return;
        List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(set.structures());
        if (left.size() == 1) {
            tryStart(left.get(0), pos, found);
            return;
        }
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0));
        random.setLargeFeatureSeed(calculator.getLevelSeed(), pos.x(), pos.z());
        int total = left.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
        while (!left.isEmpty()) {
            int value = random.nextInt(total);
            int index = 0;
            for (StructureSet.StructureSelectionEntry entry : left) {
                value -= entry.weight();
                if (value < 0) break;
                index++;
            }
            StructureSet.StructureSelectionEntry entry = left.get(index);
            if (tryStart(entry, pos, found)) return;
            left.remove(index);
            total -= entry.weight();
        }
    }

    private boolean tryStart(StructureSet.StructureSelectionEntry entry, ChunkPos pos, List<FoundStructure> found) {
        var structure = entry.structure();
        StructureStart start = structure.value().generate(structure, world.dimension(), world.registryAccess(), generator,
                generator.getBiomeSource(), calculator.randomState().createClimateSampler(SamplerContext.builder().enableCaches().build()), calculator.randomState(), world.getStructureTemplateManager(), calculator.getLevelSeed(),
                pos, 0, world, structure.value().biomes()::contains);
        if (!start.isValid()) return false;
        BoundingBox box = start.getBoundingBox();
        found.add(new FoundStructure(StructureType.of(structure), structure.unwrapKey().orElseThrow().identifier(), pos,
                box.getCenter().getX(), box.getCenter().getY(), box.getCenter().getZ()));
        return true;
    }
}
