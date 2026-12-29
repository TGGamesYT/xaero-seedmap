package dev.tggamesyt.xaeroseedmap;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** The mod's settings, saved in config/xaeroseedmap.json. Only used on the client thread, apart from plain reads. */
public final class SeedConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Minecraft.getInstance().gameDirectory.toPath().resolve("config/xaeroseedmap.json");
    private static SeedConfig instance;

    public boolean terrain = true;
    public boolean minimapTerrain = true;
    /** The path of the picture behind the world map, or null. */
    public String background;
    public boolean structures = true;
    public boolean minimapStructures = true;
    /** How far from the middle of the map, in blocks, terrain is generated exactly. Beyond it stays a preview. */
    public int distance = 2048;
    /** 0 = automatic */
    public int threads = 0;
    /** Structures that aren't shown. These are so common that they would cover the map. */
    public Set<String> hidden = new TreeSet<>(Set.of("mineshafts", "nether_fossils"));
    /** World or server -> what was set for it. */
    public Map<String, WorldSeed> worlds = new TreeMap<>();

    public static final class WorldSeed {
        /** null = found out by itself, if possible */
        public Long seed;
        /** World type for servers, as they don't tell. One of the game's world presets. */
        public String type;
    }

    public static SeedConfig get() {
        if (instance == null) {
            try (Reader reader = Files.newBufferedReader(FILE)) {
                instance = GSON.fromJson(reader, SeedConfig.class);
            } catch (IOException | RuntimeException e) {
                if (Files.exists(FILE)) XaeroSeedMap.LOGGER.error("Could not read {}, using the defaults", FILE, e);
            }
            if (instance == null) instance = new SeedConfig();
            if (instance.hidden == null) instance.hidden = new TreeSet<>();
            instance.hidden.removeIf(Objects::isNull); // what a comma too many is read as
            if (instance.worlds == null) instance.worlds = new TreeMap<>();
        }
        return instance;
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(this, writer);
            }
        } catch (IOException e) {
            XaeroSeedMap.LOGGER.error("Could not save {}", FILE, e);
        }
    }

    /** What the current world or server is saved under, or null outside of a world. */
    public static String currentWorld() {
        Minecraft client = Minecraft.getInstance();
        if (client.getSingleplayerServer() != null) {
            return "singleplayer/" + client.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize().getFileName();
        }
        if (client.level == null) return null;
        ServerData server = client.getCurrentServer();
        return server == null ? "multiplayer/unknown" : "multiplayer/" + server.ip;
    }

    /** The settings of the current world. Changes to it are kept if it is saved. */
    public WorldSeed current() {
        String world = currentWorld();
        return world == null ? new WorldSeed() : worlds.computeIfAbsent(world, key -> new WorldSeed());
    }

    public boolean isShown(String structure) {
        return !hidden.contains(structure);
    }

    public void setShown(String structure, boolean shown) {
        if (shown) hidden.remove(structure);
        else hidden.add(structure);
        save();
    }
}
