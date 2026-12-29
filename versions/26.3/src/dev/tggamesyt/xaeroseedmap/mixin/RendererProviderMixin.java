package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.map.WorldMapDrawing;
import java.util.HashSet;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.graphics.CustomRenderTypes;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;

/** The world map is about to draw the explored parts when it takes the first of its two renderers. */
@Mixin(value = MultiTextureRenderTypeRendererProvider.class, remap = false)
abstract class RendererProviderMixin {
    @Shadow private HashSet<MultiTextureRenderTypeRenderer> usedRenderers;

    @Inject(method = "getRenderer(Lnet/minecraft/client/renderer/rendertype/RenderType;)Lxaero/map/graphics/renderer/multitexture/MultiTextureRenderTypeRenderer;", at = @At("HEAD"))
    private void xaeroseedmap$draw(RenderType type, CallbackInfoReturnable<MultiTextureRenderTypeRenderer> info) {
        if (type == CustomRenderTypes.MAP && usedRenderers.isEmpty()) WorldMapDrawing.draw((MultiTextureRenderTypeRendererProvider) (Object) this);
    }
}
