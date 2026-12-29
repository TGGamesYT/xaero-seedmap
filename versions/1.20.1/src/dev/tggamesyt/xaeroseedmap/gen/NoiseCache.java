package dev.tggamesyt.xaeroseedmap.gen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.KeyDispatchDataCodec;
import dev.tggamesyt.xaeroseedmap.mixin.ClimateSamplerAccessor;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Makes looking up single biomes several times faster. The height of the land, its erosion and others are built from
 * the same few noises, and the game marks those as worth remembering. But it only does so while generating chunks.
 */
final class NoiseCache implements DensityFunction.Visitor {
    private final Map<DensityFunction, DensityFunction> known = new HashMap<>();

    private NoiseCache() {}

    static void addTo(RandomState noise) {
        // changed instead of replaced, because Fabric API keeps something of its own in there
        ClimateSamplerAccessor fields = (ClimateSamplerAccessor) (Object) noise.sampler();
        NoiseRouter router = noise.router();
        NoiseCache cache = new NoiseCache();
        fields.xaeroseedmap$setTemperature(router.temperature().mapAll(cache));
        fields.xaeroseedmap$setHumidity(router.vegetation().mapAll(cache));
        fields.xaeroseedmap$setContinentalness(router.continents().mapAll(cache));
        fields.xaeroseedmap$setErosion(router.erosion().mapAll(cache));
        fields.xaeroseedmap$setDepth(router.depth().mapAll(cache));
        fields.xaeroseedmap$setWeirdness(router.ridges().mapAll(cache));
    }

    @Override
    public DensityFunction apply(DensityFunction function) {
        return known.computeIfAbsent(function, f -> {
            if (!(f instanceof DensityFunctions.MarkerOrMarked wrapper)) return f;
            Object type = wrapper.type(); // of a class that isn't public
            boolean column = type instanceof StringRepresentable named && List.of("flat_cache", "cache_2d").contains(named.getSerializedName());
            return column ? new Column(wrapper.wrapped()) : wrapper.wrapped();
        });
    }

    /** A function that is the same at all heights, and its last result on each thread. */
    private static final class Column implements DensityFunction.SimpleFunction {
        private static final class Last {
            int x = Integer.MIN_VALUE, z;
            double value;
        }

        private final DensityFunction function;
        private final ThreadLocal<Last> last = ThreadLocal.withInitial(Last::new);

        Column(DensityFunction function) {
            this.function = function;
        }

        @Override
        public double compute(FunctionContext pos) {
            Last last = this.last.get();
            if (last.x != pos.blockX() || last.z != pos.blockZ()) {
                last.value = function.compute(pos);
                last.x = pos.blockX();
                last.z = pos.blockZ();
            }
            return last.value;
        }

        @Override public double minValue() { return function.minValue(); }
        @Override public double maxValue() { return function.maxValue(); }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return function.codec(); }
    }
}
