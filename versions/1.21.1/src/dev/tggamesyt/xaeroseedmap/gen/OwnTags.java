package dev.tggamesyt.xaeroseedmap.gen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;

/** Reads the tags of blocks, items and so on, without changing the ones the game uses. */
final class OwnTags {
    private OwnTags() {}

    static Map<TagKey<?>, SeedThread.Tag> load(ResourceManager resources) {
        Map<TagKey<?>, SeedThread.Tag> tags = new HashMap<>();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) load(resources, registry, tags);
        return tags;
    }

    private static <T> void load(ResourceManager resources, Registry<T> registry, Map<TagKey<?>, SeedThread.Tag> tags) {
        new TagLoader<Holder<T>>(id -> registry.getHolder(ResourceKey.create(registry.key(), id)), Registries.tagsDirPath(registry.key())).loadAndBuild(resources)
                .forEach((id, entries) -> tags.put(TagKey.create(registry.key(), id), new SeedThread.Tag(List.copyOf(entries), Set.copyOf(entries))));
    }
}
