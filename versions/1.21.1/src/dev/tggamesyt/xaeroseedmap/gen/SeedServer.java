package dev.tggamesyt.xaeroseedmap.gen;

import com.mojang.authlib.GameProfile;
import net.minecraft.SystemReport;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.debugchart.SampleLogger;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.LevelStorageSource;
import com.mojang.datafixers.DataFixer;

import java.net.Proxy;

/**
 * The game's world generator needs a server and a world object. This one is never started: it has no thread, no
 * players and no ticks, and nothing in it is ever saved.
 */
final class SeedServer extends MinecraftServer {
    static final ChunkProgressListener NO_LISTENER = new ChunkProgressListener() {
        @Override public void updateSpawnPos(ChunkPos spawnPos) {}
        @Override public void onStatusChange(ChunkPos pos, ChunkStatus status) {}
        @Override public void start() {}
        @Override public void stop() {}
    };

    SeedServer(LevelStorageSource.LevelStorageAccess session, PackRepository packs, WorldStem loader, DataFixer fixer) {
        super(Thread.currentThread(), session, packs, loader, Proxy.NO_PROXY, fixer,
                new Services(null, null, null, null), radius -> NO_LISTENER);
        LayeredRegistryAccess<RegistryLayer> registries = loader.registries();
        this.setPlayerList(new PlayerList(this, registries, session.createPlayerStorage(), 1) {});
    }

    /** Nothing ever runs this server's task queue, so tasks (points of interest, caches) are dropped. */
    @Override public void execute(Runnable task) {}

    @Override protected boolean initServer() { return false; }
    @Override public int getOperatorUserPermissionLevel() { return 0; }
    @Override public int getFunctionCompilationLevel() { return 0; }
    @Override public boolean shouldRconBroadcast() { return false; }
    @Override protected SampleLogger getTickTimeLogger() { return null; }
    @Override public boolean isTickTimeLoggingEnabled() { return false; }
    @Override public SystemReport fillServerSystemReport(SystemReport details) { return details; }
    @Override public boolean isDedicatedServer() { return false; }
    @Override public int getRateLimitPacketsPerSecond() { return 0; }
    @Override public boolean isEpollEnabled() { return false; }
    @Override public boolean isCommandBlockEnabled() { return false; }
    @Override public boolean isPublished() { return false; }
    @Override public boolean shouldInformAdmins() { return false; }
    @Override public boolean isSingleplayerOwner(GameProfile profile) { return false; }
    @Override public boolean forceSynchronousWrites() { return false; }
}
