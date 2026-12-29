package dev.tggamesyt.xaeroseedmap.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import xaero.map.region.MapPixel;

@Mixin(value = MapPixel.class, remap = false)
public interface MapPixelAccessor {
    @Accessor("light") byte xaeroseedmap$getLight();
    @Accessor("glowing") boolean xaeroseedmap$isGlowing();
}
