package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.map.MapShader;
import net.minecraft.client.renderer.ShaderManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ShaderManager.class)
abstract class ShaderMixin {
    @ModifyArg(method = "loadShader", index = 1, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/google/common/collect/ImmutableMap$Builder;put(Ljava/lang/Object;Ljava/lang/Object;)Lcom/google/common/collect/ImmutableMap$Builder;"))
    private static Object xaeroseedmap$change(Object source) {
        return MapShader.change((String) source);
    }
}
