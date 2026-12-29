package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.map.WorldMapDrawing;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.WorldMap;
import xaero.map.common.config.option.WorldMapProfiledConfigOptions;
import xaero.map.graphics.MapRenderHelper;

/** The name of the biome under the mouse is shown on the generated map as well. */
@Mixin(value = MapRenderHelper.class, remap = false)
abstract class MapRenderHelperMixin {
    @Shadow
    public static void drawCenteredStringWithBackground(GuiGraphicsExtractor context, Font font, String text, int x, int y, int color,
                                                        float red, float green, float blue, float alpha) {}

    /** The coordinates have no height where nothing is explored, and then the map doesn't show a biome below them. */
    @Inject(method = "drawCenteredStringWithBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIFFFF)V", at = @At("RETURN"))
    private static void xaeroseedmap$drawBiome(GuiGraphicsExtractor context, Font font, String text, int x, int y, int color,
                                               float red, float green, float blue, float alpha, CallbackInfo info) {
        if (!text.startsWith("X: ") || text.contains(" Y: ")
                || !(Boolean) WorldMap.INSTANCE.getConfigs().getClientConfigManager().getEffective(WorldMapProfiledConfigOptions.DISPLAY_HOVERED_BIOME)) return;
        ResourceKey<Biome> biome = WorldMapDrawing.hoveredBiome();
        if (biome == null) return;
        drawCenteredStringWithBackground(context, font, I18n.get(biome.identifier().toLanguageKey("biome")), x, y + 10, color, red, green, blue, alpha);
    }
}
