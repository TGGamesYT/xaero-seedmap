package dev.tggamesyt.xaeroseedmap.mixin;

import xaero.common.minimap.render.MinimapRendererHelper;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.terrain.SeedMap;
import dev.tggamesyt.xaeroseedmap.terrain.TileLayer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;
import xaero.common.mods.SupportXaeroWorldmap;
import xaero.map.MapProcessor;

/** Draws the generated map where the minimap draws the chunks of the world map, before those. */
@Mixin(value = SupportXaeroWorldmap.class, remap = false)
abstract class SupportXaeroWorldmapMixin {
    @Inject(method = "renderChunks", at = @At("HEAD"))
    private void xaeroseedmap$draw(PoseStack matrices, int minX, int maxX, int minZ, int maxZ, int minViewX, int maxViewX, int minViewZ, int maxViewZ,
                                   MapProcessor processor, int caveLayer, boolean load, boolean reload, int reloadVersion, int settingsHash,
                                   int caveStart, int caveDepth, boolean moving, boolean noCaveMaps, boolean slimeChunks, int chunkX, int chunkZ, int tileX, int tileZ,
                                   int insideX, int insideZ, Long seed, MultiTextureRenderTypeRenderer renderer, MultiTextureRenderTypeRenderer noLight,
                                   MinimapRendererHelper helper, VertexConsumer overlay, CallbackInfo info) {
        SeedMap map = SeedMap.get();
        if (map == null || !SeedConfig.get().minimapTerrain) return;
        TileLayer layer = map.layer(processor);
        if (layer == null) return;
        Matrix4f matrix = matrices.last().pose();
        int playerX = 64 * chunkX + 16 * tileX + insideX, playerZ = 64 * chunkZ + 16 * tileZ + insideZ;
        layer.draw(false, playerX, playerZ, minX * 64, minZ * 64, maxX * 64 + 63, maxZ * 64 + 63, 0,
                (texture, x, z, size) -> helper.prepareMyTexturedModalRect(matrix, x - playerX, z - playerZ, 0, size, size, size, -size, size, texture, renderer));
    }
}
