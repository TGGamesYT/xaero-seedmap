package dev.tggamesyt.xaeroseedmap.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import xaero.lib.client.gui.ScreenBase;

/** A window in the middle of the world map. */
abstract class PopupScreen extends ScreenBase {
    static final int PADDING = 6;

    int left, top, panelWidth, panelHeight;

    PopupScreen(Screen parent, Screen map, Component title) {
        super(parent, map, title);
        canSkipWorldRender = true; // no hotbar and minimap over the map
    }

    void setSize(int width, int height) {
        panelWidth = width;
        panelHeight = height;
        left = (this.width - width) / 2;
        top = (this.height - height) / 2;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        double mouseX = event.x(), mouseY = event.y();
        if (mouseX >= left && mouseX < left + panelWidth && mouseY >= top && mouseY < top + panelHeight) return false;
        goBack();
        return true;
    }

    protected void drawPanel(GuiGraphicsExtractor context) {
        context.fill(left, top, left + panelWidth, top + panelHeight, 0xE0101010);
        context.outline(left, top, panelWidth, panelHeight, 0xFF808080);
        context.centeredText(font, title, width / 2, top + 6, -1);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float ticks) {
        renderEscapeScreen(context, -1, -1, ticks);
        context.nextStratum();
        drawPanel(context);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float ticks) {
        super.extractRenderState(context, mouseX, mouseY, ticks);
        renderTooltips(context, mouseX, mouseY, ticks);
    }
}
