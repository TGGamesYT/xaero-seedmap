package dev.tggamesyt.xaeroseedmap;

/** SeedCrackerX calls this with the seed it found. */
public class SeedCrackerHook {
    public static void crackedSeed(long seed) throws ReflectiveOperationException {
        Class.forName("dev.tggamesyt.xaeroseedmap." + MixinSelector.VERSION + ".XaeroSeedMapClient")
                .getMethod("crackedSeed", long.class).invoke(null, seed);
    }
}
