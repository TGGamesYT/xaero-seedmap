package dev.tggamesyt.xaeroseedmap.mixin;

import com.mojang.blaze3d.shaders.Program;
import dev.tggamesyt.xaeroseedmap.map.MapShader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Program.class)
abstract class ShaderMixin {
    @ModifyArg(method = "compileShaderInternal", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/preprocessor/GlslPreprocessor;process(Ljava/lang/String;)Ljava/util/List;"))
    private static String xaeroseedmap$change(String source) {
        return MapShader.change(source);
    }
}
