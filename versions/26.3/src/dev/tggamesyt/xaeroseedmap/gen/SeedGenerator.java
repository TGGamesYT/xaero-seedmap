package dev.tggamesyt.xaeroseedmap.gen;

import net.minecraft.world.level.storage.LevelDataAndDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.server.permissions.PermissionSet;
import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.level.validation.ContentValidationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

/** Minecraft's world generator for one seed, separate from the world that is being played in. */
public final class SeedGenerator implements AutoCloseable {
    public final long seed;
    /** Differs whenever the same seed would give another world: other data packs, world type, game version or mods. */
    public final String id;
    private final Path directory;
    private final LevelStorageSource.LevelStorageAccess session;
    private final SeedServer server;
    private final PrimaryLevelData properties;
    private final CloseableResourceManager ownResources;
    private final Map<ResourceKey<Level>, SeedWorld> worlds = new HashMap<>();
    private boolean closed;
    /** For {@link SeedThread}, null in the world of a server on this computer, which has set the ones of the game. */
    public final Map<TagKey<?>, SeedThread.Tag> tags;

    /**
     * Takes a while, so it shouldn't be called on the client thread.
     * @param running the world being played in if that is on this computer, whose generator settings are then used
     * @param preset world type to use otherwise
     */
    public SeedGenerator(long seed, MinecraftServer running, ResourceKey<WorldPreset> preset) throws IOException, ContentValidationException {
        this.seed = seed;
        directory = Files.createTempDirectory("xaeroseedmap");
        CloseableResourceManager resources = null;
        LevelStorageSource.LevelStorageAccess session = null;
        try {
            session = LevelStorageSource.createDefault(directory).validateAndCreateAccess("world");
            LayeredRegistryAccess<RegistryLayer> registries;
            WorldDataConfiguration dataConfiguration;
            PackRepository packs;
            CloseableResourceManager usedResources;
            boolean structures = true;
            if (running != null) {
                dataConfiguration = running.getWorldData().getDataConfiguration();
                packs = running.getPackRepository();
                usedResources = (CloseableResourceManager) running.getResourceManager();
                structures = running.getWorldGenSettings().options().generateStructures();
                // separate ones, as some mods change the registries of each server that starts
                registries = loadRegistries(usedResources, (worldgen, all) -> copyDimensions(running, all));
            } else {
                packs = new PackRepository(new ServerPacksSource(Minecraft.getInstance().directoryValidator()));
                var loaded = new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true).createResourceManager();
                dataConfiguration = loaded.getFirst();
                usedResources = resources = loaded.getSecond();
                registries = loadRegistries(resources, (worldgen, all) ->
                        worldgen.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(preset).value().createWorldDimensions());
            }
            ownResources = resources;
            tags = running == null ? OwnTags.load(resources) : null;
            this.session = session;

            // the recipes, loot tables and so on of this server are never used
            ReloadableServerResources contents = ReloadableServerResources.loadResources(ResourceManager.Empty.INSTANCE, registries, List.of(),
                    dataConfiguration.enabledFeatures(), Commands.CommandSelection.INTEGRATED, PermissionSet.NO_PERMISSIONS, Runnable::run, Runnable::run).join();
            LevelSettings info = new LevelSettings("Seed Map", GameType.SPECTATOR,
                    new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), false, dataConfiguration);
            properties = new PrimaryLevelData(info, PrimaryLevelData.SpecialWorldProperty.NONE, com.mojang.serialization.Lifecycle.stable());
            server = new SeedServer(session, packs, new WorldStem(usedResources, contents, registries, new LevelDataAndDimensions.WorldDataAndGenSettings(
                    properties, WorldGenSettings.of(new WorldOptions(seed, structures, false), registries.compositeAccess()))), DataFixers.getDataFixer());
            id = Long.toHexString(seed) + "-" + Integer.toHexString(describe(registries.compositeAccess(), dataConfiguration, structures).hashCode() + (tags == null ? 0 : 1));
        } catch (Throwable t) {
            if (resources != null) resources.close();
            if (session != null) session.close();
            deleteDirectory();
            throw t;
        }
    }

    /** What the game does when it creates a world, but without touching the tags of the registries in use. */
    private static LayeredRegistryAccess<RegistryLayer> loadRegistries(
            ResourceManager resources, BiFunction<RegistryAccess, HolderLookup.Provider, WorldDimensions> chosen) {
        LayeredRegistryAccess<RegistryLayer> registries = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> tags = TagLoader.loadTagsForExistingRegistries(resources, registries.getLayer(RegistryLayer.STATIC));
        List<HolderLookup.RegistryLookup<?>> fixed = TagLoader.buildUpdatedLookups(
                registries.getAccessForLoading(RegistryLayer.WORLD), tags);
        RegistryAccess.Frozen worldgen = RegistryDataLoader.load(resources, fixed, worldRegistries(), Runnable::run).join();
        List<HolderLookup.RegistryLookup<?>> all = Stream.concat(fixed.stream(), worldgen.listRegistries()).toList();
        RegistryAccess.Frozen dimensions = RegistryDataLoader.load(resources, all, RegistryDataLoader.DIMENSION_REGISTRIES, Runnable::run).join();
        RegistryAccess.Frozen config = chosen.apply(worldgen, HolderLookup.Provider.create(all.stream()))
                .bake(dimensions.lookupOrThrow(Registries.LEVEL_STEM)).dimensionsRegistryAccess();
        return registries.replaceFrom(RegistryLayer.WORLD, worldgen, config);
    }

    /** The dimensions of a running server, but with everything they refer to taken from other registries. */
    private static WorldDimensions copyDimensions(MinecraftServer running, HolderLookup.Provider registries) {
        RegistryOps<JsonElement> from = running.registryAccess().createSerializationContext(JsonOps.INSTANCE), to = registries.createSerializationContext(JsonOps.INSTANCE);
        Map<ResourceKey<LevelStem>, LevelStem> copies = new HashMap<>();
        running.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).listElements().forEach(entry -> copies.put(entry.key(),
                LevelStem.CODEC.parse(to, LevelStem.CODEC.encodeStart(from, entry.value()).getOrThrow()).getOrThrow()));
        return new WorldDimensions(copies);
    }

    /** With the ones that mods add, which Fabric API keeps in a list of its own. */
    @SuppressWarnings("unchecked")
    private static List<RegistryDataLoader.RegistryData<?>> worldRegistries() {
        try {
            return (List<RegistryDataLoader.RegistryData<?>>) Class.forName("net.fabricmc.fabric.api.event.registry.DynamicRegistries").getMethod("getWorldRegistries").invoke(null);
        } catch (ReflectiveOperationException e) {
            return RegistryDataLoader.WORLD_REGISTRIES;
        }
    }

    private static String describe(RegistryAccess registries, WorldDataConfiguration data, boolean structures) {
        StringBuilder text = new StringBuilder(SharedConstants.getCurrentVersion().id()).append(structures).append(data.dataPacks().getEnabled());
        RegistryOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
        registries.lookupOrThrow(Registries.LEVEL_STEM).listElements()
                .sorted(Comparator.comparing(entry -> entry.key().identifier()))
                .forEach(entry -> text.append(entry.key().identifier()).append(LevelStem.CODEC.encodeStart(ops, entry.value()).result()));
        // data packs and mods can change anything in here
        worldRegistries().forEach(registry -> describe(registry, registries, ops, text));
        return text.toString();
    }

    private static <T> void describe(RegistryDataLoader.RegistryData<T> data, RegistryAccess registries, RegistryOps<JsonElement> ops, StringBuilder text) {
        registries.lookupOrThrow(data.key()).listElements().sorted(Comparator.comparing(entry -> entry.key().identifier())).forEach(entry ->
                text.append(entry.key().identifier()).append(data.elementCodec().encodeStart(ops, entry.value()).result()));
    }

    /** @return null if the dimension doesn't exist, for example because a server made it up */
    public synchronized SeedWorld world(ResourceKey<Level> key) {
        if (closed) return null;
        SeedWorld world = worlds.get(key);
        if (world == null) {
            Identifier id = key.identifier();
            LevelStem options = server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM).getValue(ResourceKey.create(Registries.LEVEL_STEM, id));
            if (options == null) return null;
            world = new SeedWorld(server, session, properties, key, options, seed);
            worlds.put(key, world);
        }
        return world;
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        for (SeedWorld world : worlds.values()) {
            try {
                world.close();
            } catch (IOException | RuntimeException e) {
                XaeroSeedMap.LOGGER.warn("Could not close {}", world, e);
            }
        }
        try {
            session.close();
        } catch (IOException e) {
            XaeroSeedMap.LOGGER.warn("Could not close the temporary world", e);
        }
        if (ownResources != null) ownResources.close();
        deleteDirectory();
    }

    private void deleteDirectory() {
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
        } catch (IOException e) {
            XaeroSeedMap.LOGGER.warn("Could not delete {}", directory, e);
        }
    }
}
