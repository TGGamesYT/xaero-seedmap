package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.gen.SeedThread;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Holder.Reference.class)
abstract class HolderMixin {
    @Inject(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("HEAD"), cancellable = true)
    private void xaeroseedmap$ownTag(TagKey<?> key, CallbackInfoReturnable<Boolean> info) {
        SeedThread.Tag tag = SeedThread.tag(key);
        if (tag != null) info.setReturnValue(tag.set().contains(this));
    }
}
