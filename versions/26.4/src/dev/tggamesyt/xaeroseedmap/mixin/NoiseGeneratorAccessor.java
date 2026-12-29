package dev.tggamesyt.xaeroseedmap.mixin;

import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(NoiseBasedChunkGenerator.class)
public interface NoiseGeneratorAccessor {
    @Invoker("buildTerrain")
    ChunkAccess xaeroseedmap$buildTerrain(ChunkAccess chunk, Blender blender, RandomState noise, StructureManager structures, WorldGenRegion region,
                                          Set<Holder<Biome>> biomes, NoiseSettings shape);
}
