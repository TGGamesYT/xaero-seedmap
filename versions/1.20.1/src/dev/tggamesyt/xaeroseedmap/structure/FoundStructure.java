package dev.tggamesyt.xaeroseedmap.structure;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import org.apache.commons.lang3.StringUtils;

/** @param x the middle of the structure, like y and z */
public record FoundStructure(StructureType type, ResourceLocation id, ChunkPos start, int x, int y, int z) {
    /** What this one is called, such as "Plains Village". */
    public Component title() {
        String path = id.getPath();
        return Component.translatableWithFallback("structure." + id.toLanguageKey(), StringUtils.capitalize(path.substring(path.lastIndexOf('/') + 1).replace('_', ' ')));
    }
}
