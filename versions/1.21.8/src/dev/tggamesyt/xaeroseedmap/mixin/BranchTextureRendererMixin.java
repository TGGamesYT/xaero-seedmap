package dev.tggamesyt.xaeroseedmap.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import xaero.map.region.texture.BranchTextureRenderer;

/** Unexplored parts of the zoomed out map are see-through, as they are when zoomed in, instead of black. */
@Mixin(value = BranchTextureRenderer.class, remap = false)
abstract class BranchTextureRendererMixin {
    @ModifyConstant(method = {"render", "ensureRenderTarget"}, constant = @Constant(intValue = 0xFF000000))
    private int xaeroseedmap$transparent(int black) {
        return 0;
    }
}
