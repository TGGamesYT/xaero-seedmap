package dev.tggamesyt.xaeroseedmap.mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(NoiseBasedChunkGenerator.class)
public interface NoiseGeneratorAccessor {
    @Invoker("createNoiseChunk") NoiseChunk xaeroseedmap$createNoise(ChunkAccess chunk, StructureManager structures, Blender blender, RandomState noise, NoiseSettings shape);
    @Invoker("doFill") void xaeroseedmap$fill(NoiseChunk noiseChunk, ChunkAccess chunk);
    @Invoker("generateCarvers") void xaeroseedmap$carve(ChunkAccess chunk, Blender blender, NoiseChunk noiseChunk, RandomState noise, BiomeManager biomes, WorldGenRegion region, MaterialRule materials);
}
