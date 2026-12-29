package dev.tggamesyt.xaeroseedmap.gen;

import net.minecraft.server.notifications.NotificationManager;
import java.util.Optional;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.notifications.EmptyNotificationService;
import net.minecraft.server.level.progress.LoggingLevelLoadListener;
import net.minecraft.SystemReport;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.Services;
import net.minecraft.server.WorldStem;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.debugchart.SampleLogger;
import net.minecraft.world.level.storage.LevelStorageSource;
import com.mojang.datafixers.DataFixer;

import java.net.Proxy;

/**
 * The game's world generator needs a server and a world object. This one is never started: it has no thread, no
 * players and no ticks, and nothing in it is ever saved.
 */
final class SeedServer extends MinecraftServer {
    SeedServer(LevelStorageSource.LevelStorageAccess session, PackRepository packs, WorldStem loader, DataFixer fixer) {
        super(Thread.currentThread(), session, packs, loader, Optional.empty(), Proxy.NO_PROXY, fixer,
                new Services(null, null, null, null, null), LoggingLevelLoadListener.forSingleplayer(), false, new NotificationManager(), 0);
        LayeredRegistryAccess<RegistryLayer> registries = loader.registries();
        this.setPlayerList(new PlayerList(this, registries, session.createPlayerStorage(), new EmptyNotificationService()) {});
    }

    /** Nothing ever runs this server's task queue, so tasks (points of interest, caches) are dropped. */
    @Override public void execute(Runnable task) {}

    @Override protected boolean initServer() { return false; }
    @Override public LevelBasedPermissionSet operatorUserPermissions() { return LevelBasedPermissionSet.ALL; }
    @Override public PermissionSet getFunctionCompilationPermissions() { return PermissionSet.NO_PERMISSIONS; }
    @Override public boolean shouldRconBroadcast() { return false; }
    @Override protected SampleLogger getTickTimeLogger() { return null; }
    @Override public boolean isTickTimeLoggingEnabled() { return false; }
    @Override public SystemReport fillServerSystemReport(SystemReport details) { return details; }
    @Override public boolean isDedicatedServer() { return false; }
    @Override public int getMaxPlayers() { return 1; }
    @Override public int getCommandSpamThresholdSeconds() { return 0; }
    @Override public int getChatSpamThresholdSeconds() { return 0; }
    @Override public int getRateLimitPacketsPerSecond() { return 0; }
    @Override public boolean useNativeTransport() { return false; }
    @Override public boolean isPublished() { return false; }
    @Override public boolean shouldInformAdmins() { return false; }
    @Override public boolean isSingleplayerOwner(NameAndId profile) { return false; }
    @Override public boolean forceSynchronousWrites() { return false; }
}
