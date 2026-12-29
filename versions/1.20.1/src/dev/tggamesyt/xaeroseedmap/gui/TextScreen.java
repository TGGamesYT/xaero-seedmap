package dev.tggamesyt.xaeroseedmap.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import xaero.lib.client.gui.ScreenBase;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

/** Where something is typed in. */
final class TextScreen extends ScreenBase {
    private final Component hint;
    private final Predicate<String> result;
    private final boolean file;
    private EditBox field;
    private String text;
    private boolean wrong;

    /**
     * @param name of the translations for its title and the hint below
     * @param result gets the text and tells whether it can be used
     * @param file whether it is the path of a picture
     */
    TextScreen(Screen parent, Screen escape, String name, String text, boolean file, Predicate<String> result) {
        super(parent, escape, Component.translatable("gui.xaeroseedmap." + name + ".title"));
        hint = Component.translatable("gui.xaeroseedmap." + name + ".hint");
        this.text = text;
        this.file = file;
        this.result = result;
    }

    @Override
    public void init() {
        super.init();
        int y = height / 7 + 27;
        field = new EditBox(font, width / 2 - 100, y, 200, 20, title);
        field.setMaxLength(1024);
        field.setValue(text);
        field.setResponder(value -> text = value);
        addRenderableWidget(field);
        setFocused(field);
        if (file) {
            addRenderableWidget(Button.builder(Component.translatable("gui.xaeroseedmap.browse"), button -> FileChooser.choose(this::choose))
                    .bounds(width / 2 + 104, y, 52, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.xaero_confirm"), button -> confirm()).bounds(width / 2 - 105, y + 50, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.xaero_cancel"), button -> goBack()).bounds(width / 2 + 5, y + 50, 100, 20).build());
    }

    private void confirm() {
        wrong = !result.test(text);
        if (!wrong) goBack();
    }

    private void choose(String path) {
        text = path;
        field.setValue(path);
    }

    /** Files can be dropped onto the window as well. */
    @Override
    public void onFilesDrop(List<Path> files) {
        if (file) choose(files.get(0).toString());
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float ticks) {
        renderBackground(context);
        super.render(context, mouseX, mouseY, ticks);
        context.drawCenteredString(font, title, width / 2, height / 7 - 13, -1);
        context.drawCenteredString(font, hint, width / 2, height / 7 + 55, wrong ? 0xFFFF5555 : 0xFFAAAAAA);
    }
}
