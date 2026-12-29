package dev.tggamesyt.xaeroseedmap.mixin;

import java.io.DataInputStream;
import xaero.map.MapProcessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.pool.buffer.PoolTextureDirectBufferUnit;
import xaero.map.region.LeveledRegion;
import xaero.map.region.texture.RegionTexture;

import java.nio.ByteBuffer;

/** The same as {@link BranchTextureRendererMixin} for zoomed out parts that were saved before. */
@Mixin(value = RegionTexture.class, remap = false)
abstract class RegionTextureMixin {
    @Shadow protected PoolTextureDirectBufferUnit colorBuffer;

    @Inject(method = "readCacheData", at = @At("RETURN"))
    private void xaeroseedmap$transparent(int minorVersion, int majorVersion, DataInputStream input, byte[] buffer, byte[] integerBuffer,
                                          LeveledRegion<?> region, MapProcessor processor, int x, int y, boolean leaf, CallbackInfo info) {
        if (region.getLevel() == 0 || colorBuffer == null) return;
        ByteBuffer colours = colorBuffer.getDirectBuffer();
        for (int i = 0; i + 4 <= colours.limit(); i += 4) {
            if (colours.get(i) == 0 && colours.get(i + 1) == 0 && colours.get(i + 2) == 0 && colours.get(i + 3) == -1) colours.put(i + 3, (byte) 0);
        }
    }
}
