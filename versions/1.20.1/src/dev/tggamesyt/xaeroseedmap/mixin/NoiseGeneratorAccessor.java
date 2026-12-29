package dev.tggamesyt.xaeroseedmap.mixin;

import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.function.Supplier;

@Mixin(NoiseBasedChunkGenerator.class)
public interface NoiseGeneratorAccessor {
    @Accessor("globalFluidPicker") Supplier<Aquifer.FluidPicker> xaeroseedmap$getFluidPicker();
    @Invoker("doCreateBiomes") void xaeroseedmap$createBiomes(Blender blender, RandomState noise, StructureManager structures, ChunkAccess chunk);
    @Invoker("doFill") ChunkAccess xaeroseedmap$fill(Blender blender, StructureManager structures, RandomState noise, ChunkAccess chunk, int minCell, int cells);
}
