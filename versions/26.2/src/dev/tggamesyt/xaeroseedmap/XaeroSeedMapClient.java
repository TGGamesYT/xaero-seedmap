package dev.tggamesyt.xaeroseedmap;

import dev.tggamesyt.xaeroseedmap.map.MinimapStructureElements;
import dev.tggamesyt.xaeroseedmap.map.StructureElements;
import dev.tggamesyt.xaeroseedmap.terrain.SeedMap;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import xaero.map.WorldMap;
import xaero.map.mods.SupportMods;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the mod does in the running game. Everything here is called by mixins, so it works the same on every mod loader. */
public final class XaeroSeedMapClient {
    private static final Pattern NUMBER = Pattern.compile("-?\\d+");
    private static boolean onWorldMap, onMinimap;

    private XaeroSeedMapClient() {}

    public static void tick() {
        SeedMap.tick();
        // Xaero's mods set these up some time after the start
        if (!onWorldMap && WorldMap.mapElementRenderHandler != null) {
            WorldMap.mapElementRenderHandler.add(new StructureElements());
            onWorldMap = true;
        }
        if (!onMinimap && onWorldMap && SupportMods.minimap()) onMinimap = MinimapStructureElements.register();
    }

    /** Uses the answer of a server to /seed. */
    public static void readSeed(Component message) {
        if (Minecraft.getInstance().getSingleplayerServer() != null || !(message.getContents() instanceof TranslatableContents content)
                || !content.getKey().equals("commands.seed.success") || content.getArgs().length == 0) return;
        Object argument = content.getArgs()[0];
        Matcher matcher = NUMBER.matcher(argument instanceof Component text ? text.getString() : argument.toString());
        if (matcher.find()) setSeed(Long.parseLong(matcher.group()));
    }

    /** Called by SeedCrackerX, from some thread, once it has found out the seed. See its entry point in fabric.mod.json. */
    public static void crackedSeed(long seed) {
        Minecraft.getInstance().execute(() -> {
            if (SeedConfig.currentWorld() != null && !Long.valueOf(seed).equals(SeedMap.seed())) setSeed(seed);
        });
    }

    static void setSeed(Long seed) {
        SeedConfig.get().current().seed = seed;
        SeedConfig.get().save();
        say(Component.translatable("gui.xaeroseedmap.seed.set", seed.toString()));
    }

    static void say(Component message) {
        Minecraft.getInstance().gui.hud.getChat().addClientSystemMessage(message);
    }
}
