package dev.tggamesyt.xaeroseedmap.gui;

import dev.tggamesyt.xaeroseedmap.XaeroSeedMap;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

import java.util.function.Consumer;

/** The system's own window to choose a picture. */
final class FileChooser {
    // these have to stay in memory until the window is closed
    private static final SDL_DialogFileFilter.Buffer TYPES = SDL_DialogFileFilter.create(1)
            .name(MemoryUtil.memUTF8("PNG, JPG")).pattern(MemoryUtil.memUTF8("png;jpg;jpeg"));
    private static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create((data, files, filter) -> chosen(files));
    private static Consumer<String> result;

    private FileChooser() {}

    static void choose(Consumer<String> result) {
        FileChooser.result = result;
        SDLDialog.SDL_ShowOpenFileDialog(CALLBACK, 0, 0, TYPES, (CharSequence) null, false);
    }

    /** @param files a list that ends with 0. If nothing was chosen, that or an empty name is all there is. */
    private static void chosen(long files) {
        if (files == 0) {
            XaeroSeedMap.LOGGER.warn("Could not open the window to choose a file: {}", SDLError.SDL_GetError());
            return;
        }
        long first = MemoryUtil.memGetAddress(files);
        if (first == 0) return;
        String file = MemoryUtil.memUTF8(first);
        if (file.isEmpty()) return;
        Minecraft.getInstance().execute(() -> result.accept(file));
    }
}
