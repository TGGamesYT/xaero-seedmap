package dev.tggamesyt.xaeroseedmap.terrain;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.TextureFormat;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;

/** A texture that is set up like those of Xaero's World Map. */
public final class MapTexture {
    private static final ByteBuffer BUFFER = BufferUtils.createByteBuffer(64 * 64 * 4);
    private static final int[] EMPTY = new int[64 * 64];

    public final GpuTexture texture;
    long lastUsed;

    /** One of 64 x 64 pixels */
    MapTexture(boolean clear) {
        this(64, 64);
        if (clear) upload(EMPTY, 0, 0, 64, 64);
    }

    MapTexture(int width, int height) {
        texture = RenderSystem.getDevice().createTexture("Xaero Seed Map", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                TextureFormat.RGBA8, width, height, 1, 1);
        texture.setTextureFilter(FilterMode.LINEAR, FilterMode.NEAREST, false);
        texture.setAddressMode(AddressMode.CLAMP_TO_EDGE);
    }

    void upload(int[] colours, int x, int y, int size) {
        upload(colours, x, y, size, size);
    }

    /** @param colours width x height pixels in ARGB */
    void upload(int[] colours, int x, int y, int width, int height) {
        ByteBuffer buffer = colours.length > 64 * 64 ? BufferUtils.createByteBuffer(width * height * 4) : BUFFER;
        buffer.clear();
        for (int i = 0; i < width * height; i++) {
            int argb = colours[i];
            buffer.putInt(argb & 0xFF00FF00 | argb << 16 & 0xFF0000 | argb >> 16 & 0xFF);
        }
        buffer.flip();
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, buffer, NativeImage.Format.RGBA, 0, 0, x, y, width, height);
    }

    void close() {
        texture.close();
    }
}
