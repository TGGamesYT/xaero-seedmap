package dev.tggamesyt.xaeroseedmap.mixin;

import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import xaero.map.region.texture.BranchTextureRenderer;

/** Unexplored parts of the zoomed out map are see-through, as they are when zoomed in, instead of black. */
@Mixin(value = BranchTextureRenderer.class, remap = false)
abstract class BranchTextureRendererMixin {
    @ModifyArg(method = {"render", "ensureRenderTarget"}, index = 1, at = @At(value = "INVOKE", target = "Lxaero/lib/client/graphics/util/TextureUtils;clearRenderTarget"))
    private Vector4fc xaeroseedmap$transparent(Vector4fc black) {
        return new Vector4f(0);
    }
}
