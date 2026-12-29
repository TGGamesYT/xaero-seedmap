package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.gen.SeedThread;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.tags.TagKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HolderSet.Named.class)
abstract class TagMixin<T> {
    @Shadow public abstract TagKey<T> key();

    @Inject(method = "contents", at = @At("HEAD"), cancellable = true)
    private void xaeroseedmap$ownTag(CallbackInfoReturnable<List<Holder<?>>> info) {
        SeedThread.Tag tag = SeedThread.tag(key());
        if (tag != null) info.setReturnValue(tag.list());
    }
}
