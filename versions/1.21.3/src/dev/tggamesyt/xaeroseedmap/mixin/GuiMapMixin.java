package dev.tggamesyt.xaeroseedmap.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.map.graphics.CustomRenderTypes;
import com.mojang.blaze3d.platform.Window;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.gui.SeedMapScreen;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;
import dev.tggamesyt.xaeroseedmap.terrain.Background;
import dev.tggamesyt.xaeroseedmap.terrain.MapTexture;
import dev.tggamesyt.xaeroseedmap.terrain.SeedMap;
import dev.tggamesyt.xaeroseedmap.terrain.TileLayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.lib.client.gui.widget.Tooltip;
import xaero.lib.client.graphics.shader.WorldMapShaderHelper;
import xaero.map.MapProcessor;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;
import xaero.map.gui.GuiMap;
import xaero.map.gui.GuiTexturedButton;
import xaero.map.gui.ScreenBase;

/** Draws the generated map in the world map's own drawing pass, before the explored parts. */
@Mixin(GuiMap.class)
abstract class GuiMapMixin extends ScreenBase {
    @Shadow(remap = false) private double cameraX;
    @Shadow(remap = false) private double cameraZ;
    @Shadow(remap = false) private double scale;
    @Shadow(remap = false) private MapProcessor mapProcessor;
    @Shadow(remap = false) private int mouseBlockPosX;
    @Shadow(remap = false) private int mouseBlockPosZ;

    private GuiMapMixin(Screen parent, Screen escape, Component title) {
        super(parent, escape, title);
    }

    /** Above Xaero's own buttons on the left. */
    @Inject(method = "init", at = @At("RETURN"))
    private void xaeroseedmap$addButton(CallbackInfo info) {
        Tooltip tooltip = new Tooltip("gui.xaeroseedmap.settings.tooltip");
        addRenderableWidget(new GuiTexturedButton(0, height - 140, 20, 20, 0, 0, 16, 16, StructureType.ICONS.withPath("textures/icons/button.png"),
                button -> minecraft.setScreen(new SeedMapScreen(this)), () -> tooltip, 256, 256));
    }

    /** Before the map takes its two renderers for textures, as there are no more than those. */
    @Inject(method = "render", at = @At(value = "INVOKE", remap = false, ordinal = 0,
            target = "Lxaero/map/graphics/renderer/multitexture/MultiTextureRenderTypeRendererProvider;getRenderer"))
    private void xaeroseedmap$draw(GuiGraphics context, int mouseX, int mouseY, float ticks, CallbackInfo info) {
        Window window = Minecraft.getInstance().getWindow();
        MapTexture background = Background.get(window.getWidth(), window.getHeight());
        SeedMap map = SeedMap.get();
        TileLayer layer = map == null || !SeedConfig.get().terrain ? null : map.layer(mapProcessor);
        if (layer == null && background == null) return;
        double halfX = window.getWidth() / 2.0 / scale, halfZ = window.getHeight() / 2.0 / scale;
        // the same block that Xaero's map counts from: it only moves by full pixels
        int originX = Mth.floor(scale < 1 ? Math.floor(cameraX * scale) / scale : cameraX), originZ = Mth.floor(scale < 1 ? Math.floor(cameraZ * scale) / scale : cameraZ);
        Matrix4f matrix = context.pose().last().pose();
        MultiTextureRenderTypeRendererProvider renderers = mapProcessor.getMultiTextureRenderTypeRenderers();
        MultiTextureRenderTypeRenderer renderer = renderers.getRenderer(
                id -> RenderSystem.setShaderTexture(0, id), MultiTextureRenderTypeRendererProvider::defaultTextureBind, CustomRenderTypes.MAP);
        if (background != null) {
            GuiMap.renderTexturedModalRectWithLighting3(matrix, (float) (cameraX - halfX - originX), (float) (cameraZ - halfZ - originZ),
                    (float) (2 * halfX), (float) (2 * halfZ), background.texture, true, renderer);
        }
        if (layer != null) {
            layer.draw(true, Mth.floor(cameraX), Mth.floor(cameraZ), Mth.floor(cameraX - halfX), Mth.floor(cameraZ - halfZ),
                    Mth.floor(cameraX + halfX), Mth.floor(cameraZ + halfZ), mapProcessor.getMapSaveLoad().mainTextureLevel,
                    (texture, x, z, size) -> GuiMap.renderTexturedModalRectWithLighting3(matrix, x - originX, z - originZ, size, size, texture, true, renderer));
        }
        // or they are what the last thing on the map before this one needed
        WorldMapShaderHelper.setBrightness(mapProcessor.getBrightness());
        WorldMapShaderHelper.setWithLight(true);
        renderers.draw(renderer);
    }

    /** The name of the biome under the mouse is shown on the generated map as well. */
    @ModifyVariable(method = "render", at = @At(value = "LOAD", ordinal = 0), ordinal = 0)
    private ResourceKey<Biome> xaeroseedmap$biome(ResourceKey<Biome> explored) {
        SeedMap map = SeedMap.get();
        if (explored != null || map == null || !SeedConfig.get().terrain) return explored;
        TileLayer layer = map.layer(mapProcessor);
        return layer == null ? null : layer.biome(mouseBlockPosX, mouseBlockPosZ);
    }
}
