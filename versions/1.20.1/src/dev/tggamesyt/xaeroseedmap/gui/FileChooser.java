package dev.tggamesyt.xaeroseedmap.gui;

import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import java.util.function.Consumer;

/** The system's own window to choose a picture. */
final class FileChooser {
    private FileChooser() {}

    static void choose(Consumer<String> result) {
        // it only returns once that window is closed
        Thread thread = new Thread(() -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer types = stack.pointers(stack.UTF8("*.png"), stack.UTF8("*.jpg"), stack.UTF8("*.jpeg"));
                String file = TinyFileDialogs.tinyfd_openFileDialog((CharSequence) null, null, types, null, false);
                if (file != null) Minecraft.getInstance().execute(() -> result.accept(file));
            }
        }, "Seed Map File Chooser");
        thread.setDaemon(true);
        thread.start();
    }
}
