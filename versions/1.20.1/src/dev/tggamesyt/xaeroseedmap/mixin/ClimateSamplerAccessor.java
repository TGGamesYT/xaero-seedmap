package dev.tggamesyt.xaeroseedmap.mixin;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Climate.Sampler.class)
public interface ClimateSamplerAccessor {
    @Mutable @Accessor("temperature") void xaeroseedmap$setTemperature(DensityFunction function);
    @Mutable @Accessor("humidity") void xaeroseedmap$setHumidity(DensityFunction function);
    @Mutable @Accessor("continentalness") void xaeroseedmap$setContinentalness(DensityFunction function);
    @Mutable @Accessor("erosion") void xaeroseedmap$setErosion(DensityFunction function);
    @Mutable @Accessor("depth") void xaeroseedmap$setDepth(DensityFunction function);
    @Mutable @Accessor("weirdness") void xaeroseedmap$setWeirdness(DensityFunction function);
}
