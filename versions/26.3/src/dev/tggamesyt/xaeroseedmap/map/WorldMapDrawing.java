package dev.tggamesyt.xaeroseedmap.map;

import com.mojang.blaze3d.platform.Window;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.terrain.Background;
import dev.tggamesyt.xaeroseedmap.terrain.MapTexture;
import dev.tggamesyt.xaeroseedmap.terrain.SeedMap;
import dev.tggamesyt.xaeroseedmap.terrain.TileLayer;
import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import org.joml.Matrix4f;
import xaero.lib.client.graphics.shader.WorldMapShaderHelper;
import xaero.lib.client.gui.ScreenBase;
import xaero.map.MapProcessor;
import xaero.map.WorldMap;
import xaero.map.graphics.CustomRenderTypes;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.map.gui.GuiMap;

/** Draws the generated map in the world map's own drawing pass, before the explored parts. */
public final class WorldMapDrawing {
    private static final Field CAMERA_X = field("cameraX"), CAMERA_Z = field("cameraZ"), SCALE = field("scale"),
            MOUSE_X = field("mouseBlockPosX"), MOUSE_Z = field("mouseBlockPosZ");

    private WorldMapDrawing() {}

    private static Field field(String name) {
        try {
            Field field = GuiMap.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("This version of Xaero's World Map is not supported", e);
        }
    }

    /** The world map, also if it is only drawn behind a window that was opened from it, or null. */
    private static GuiMap screen() {
        Screen current = Minecraft.getInstance().gui.screen();
        while (!(current instanceof GuiMap) && current instanceof ScreenBase window) current = window.escape;
        return current instanceof GuiMap screen ? screen : null;
    }

    /** The biome under the mouse on the generated map, or null. */
    public static ResourceKey<Biome> hoveredBiome() {
        SeedMap map = SeedMap.get();
        GuiMap screen = screen();
        if (map == null || screen == null || !SeedConfig.get().terrain) return null;
        TileLayer layer = map.layer(screen.getMapProcessor());
        try {
            return layer == null ? null : layer.biome(MOUSE_X.getInt(screen), MOUSE_Z.getInt(screen));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void draw(MultiTextureRenderTypeRendererProvider renderers) {
        GuiMap screen = screen();
        if (screen == null) return;
        MapProcessor processor = screen.getMapProcessor();
        if (processor.getMultiTextureRenderTypeRenderers() != renderers) return;
        Window window = Minecraft.getInstance().getWindow();
        MapTexture background = Background.get(window.getWidth(), window.getHeight());
        SeedMap map = SeedMap.get();
        TileLayer layer = map == null || !SeedConfig.get().terrain ? null : map.layer(processor);
        if (layer == null && background == null) return;
        double cameraX, cameraZ, scale;
        try {
            cameraX = CAMERA_X.getDouble(screen);
            cameraZ = CAMERA_Z.getDouble(screen);
            scale = SCALE.getDouble(screen);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        double halfX = window.getWidth() / 2.0 / scale, halfZ = window.getHeight() / 2.0 / scale;
        // the same block that Xaero's map counts from: it only moves by full pixels
        int originX = Mth.floor(scale < 1 ? Math.floor(cameraX * scale) / scale : cameraX), originZ = Mth.floor(scale < 1 ? Math.floor(cameraZ * scale) / scale : cameraZ);
        Matrix4f matrix = WorldMap.worldMapClientOnly.getMapScreenPoseStack().last().pose();
        MultiTextureRenderTypeRenderer renderer = renderers.getRenderer("Sampler0", CustomRenderTypes.MAP);
        if (background != null) {
            GuiMap.renderTexturedModalRectWithLighting3(matrix, (float) (cameraX - halfX - originX), (float) (cameraZ - halfZ - originZ),
                    (float) (2 * halfX), (float) (2 * halfZ), background.view, true, renderer);
        }
        if (layer != null) {
            layer.draw(true, Mth.floor(cameraX), Mth.floor(cameraZ), Mth.floor(cameraX - halfX), Mth.floor(cameraZ - halfZ),
                    Mth.floor(cameraX + halfX), Mth.floor(cameraZ + halfZ), processor.getMapSaveLoad().mainTextureLevel,
                    (texture, x, z, size) -> GuiMap.renderTexturedModalRectWithLighting3(matrix, x - originX, z - originZ, size, size, texture, true, renderer));
        }
        // or they are what the last thing on the map before this one needed
        WorldMapShaderHelper.setBrightness(processor.getBrightness());
        WorldMapShaderHelper.setWithLight(true);
        renderers.draw(renderer);
    }
}
