package dev.tggamesyt.xaeroseedmap.gen;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;

/**
 * Generates with the tags of the generator's own data packs. Those of blocks belong to the whole game, where they are
 * replaced with the ones of the server that is played on, which can be others or be missing.
 */
public final class SeedThread extends Thread {
    public record Tag(List<Holder<?>> list, Set<Holder<?>> set) {}

    private final Map<TagKey<?>, Tag> tags;

    /** @param tags null to use the ones of the game */
    public SeedThread(Runnable work, String name, Map<TagKey<?>, Tag> tags) {
        super(work, name);
        this.tags = tags;
    }

    /** null if the one of the game has to be used */
    public static Tag tag(TagKey<?> key) {
        return Thread.currentThread() instanceof SeedThread thread && thread.tags != null ? thread.tags.get(key) : null;
    }
}
