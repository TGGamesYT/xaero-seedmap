package dev.tggamesyt.xaeroseedmap.map;

/**
 * When zoomed out, the graphics card mixes up to four pixels of the map. Unexplored ones are black, which made dark
 * lines around everything explored, so they are left out here.
 */
public final class MapShader {
    private static final String COLOUR = "vec4 color = texture(Sampler0, texCoord0);";
    private static final String CHANGED = COLOUR + """

            if (color == vec4(0)) discard;
            ivec2 last = textureSize(Sampler0, 0) - 1;
            vec2 position = texCoord0 * vec2(last + 1);
            vec2 zoom = fwidth(position);
            if (max(zoom.x, zoom.y) > 1.0) {
                if (texelFetch(Sampler0, clamp(ivec2(position), ivec2(0), last), 0) == vec4(0)) discard;
                position -= 0.5;
                vec2 part = fract(position);
                vec4 sum = vec4(0);
                float weight = 0.0;
                int explored = 0;
                for (int i = 0; i < 4; i++) {
                    ivec2 corner = ivec2(i & 1, i >> 1);
                    vec4 pixel = texelFetch(Sampler0, clamp(ivec2(floor(position)) + corner, ivec2(0), last), 0);
                    if (pixel == vec4(0)) continue;
                    vec2 shares = mix(1.0 - part, part, vec2(corner));
                    sum += pixel * shares.x * shares.y;
                    weight += shares.x * shares.y;
                    explored++;
                }
                if (explored < 4) color = sum / weight;
            }
            """;

    private MapShader() {}

    /** Changes the source of a shader if it is the one of Xaero's map. */
    public static String change(String source) {
        return source.contains("WithLight") ? source.replace(COLOUR, CHANGED) : source;
    }
}
