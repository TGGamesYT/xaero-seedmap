package dev.tggamesyt.xaeroseedmap.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Blender.class)
public interface BlenderInvoker {
    @Invoker("<init>")
    static Blender xaeroseedmap$create(Long2ObjectOpenHashMap<BlendingData> heights, Long2ObjectOpenHashMap<BlendingData> densities, CarvingMask.Filter carving) {
        throw new AssertionError();
    }
}
