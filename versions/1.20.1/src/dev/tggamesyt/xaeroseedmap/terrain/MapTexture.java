package dev.tggamesyt.xaeroseedmap.terrain;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.IntBuffer;

/** A texture that is set up like those of Xaero's World Map. */
public final class MapTexture {
    private static final IntBuffer BUFFER = BufferUtils.createIntBuffer(64 * 64);
    private static final int[] EMPTY = new int[64 * 64];

    /** The number OpenGL gave it. */
    public final int texture;
    long lastUsed;

    /** One of 64 x 64 pixels */
    MapTexture(boolean clear) {
        this(64, 64);
        if (clear) upload(EMPTY, 0, 0, 64, 64);
    }

    MapTexture(int width, int height) {
        texture = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(texture);
        parameter(GL12.GL_TEXTURE_MAX_LEVEL, 0);
        parameter(GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        parameter(GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        parameter(GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        parameter(GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, null);
    }

    private static void parameter(int name, int value) {
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, name, value);
    }

    void upload(int[] colours, int x, int y, int size) {
        upload(colours, x, y, size, size);
    }

    /** @param colours width x height pixels in ARGB */
    void upload(int[] colours, int x, int y, int width, int height) {
        IntBuffer buffer = colours.length > 64 * 64 ? BufferUtils.createIntBuffer(width * height) : BUFFER;
        buffer.clear();
        buffer.put(colours, 0, width * height).flip();
        GlStateManager._bindTexture(texture);
        // others leave these behind for only a part of an image
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, width, height, GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer);
    }

    void close() {
        TextureUtil.releaseTextureId(texture);
    }
}
