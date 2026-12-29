package dev.tggamesyt.xaeroseedmap.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** A popup over the world map to choose which structures are on it. */
final class StructureScreen extends PopupScreen {
    private static final int ROW = 20;

    private final List<StructureType> types = new ArrayList<>();
    private int columns, columnWidth, rows, scroll;

    StructureScreen(Screen parent, Screen map) {
        super(parent, map, Component.translatable("gui.xaeroseedmap.choose"));
        StructureType.all().forEach(types::add);
    }

    @Override
    protected void init() {
        super.init();
        int widest = 0;
        for (StructureType type : types) widest = Math.max(widest, font.width(type.title()));
        columnWidth = Math.min(widest + 48, (width - 2 * PADDING - 8) / 2);
        columns = Math.max(1, Math.min((width - 2 * PADDING - 8) / columnWidth, 3));
        int all = Mth.positiveCeilDiv(types.size(), columns);
        rows = Math.max(1, Math.min((height - 60) / ROW, all));
        scroll = Math.max(0, Math.min(scroll, all - rows));
        setSize(columns * columnWidth + 2 * PADDING, rows * ROW + 50);
        for (int i = scroll * columns; i < Math.min(types.size(), (scroll + rows) * columns); i++) {
            addRenderableWidget(new Entry(types.get(i), left + PADDING + i % columns * columnWidth, top + 18 + (i / columns - scroll) * ROW));
        }
        int buttonWidth = Math.min(100, (panelWidth - 2 * PADDING - 8) / 3), y = top + panelHeight - 26, x = width / 2 - buttonWidth * 3 / 2 - 4;
        addRenderableWidget(Button.builder(Component.translatable("gui.xaeroseedmap.choose.all"), button -> showAll(true)).bounds(x, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.xaeroseedmap.choose.none"), button -> showAll(false)).bounds(x + buttonWidth + 4, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> goBack()).bounds(x + 2 * buttonWidth + 8, y, buttonWidth, 20).build());
    }

    private void showAll(boolean shown) {
        for (StructureType type : types) SeedConfig.get().setShown(type.name(), shown);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int before = scroll;
        scroll = Math.max(0, Math.min(scroll - (int) Math.signum(vertical), Mth.positiveCeilDiv(types.size(), columns) - rows));
        if (scroll != before) rebuildWidgets();
        return true;
    }

    @Override
    protected void drawPanel(GuiGraphics context) {
        super.drawPanel(context);
        int all = Mth.positiveCeilDiv(types.size(), columns);
        if (rows < all) {
            int length = rows * ROW, x = left + panelWidth - 4;
            context.fill(x, top + 18 + length * scroll / all, x + 2, top + 18 + length * (scroll + rows) / all, 0xFFA0A0A0);
        }
    }

    /** Icon, name and whether it is shown. */
    private final class Entry extends AbstractButton {
        private final StructureType type;

        Entry(StructureType type, int x, int y) {
            super(x, y, columnWidth, ROW, type.title());
            this.type = type;
        }

        @Override
        public void onPress() {
            SeedConfig.get().setShown(type.name(), !SeedConfig.get().isShown(type.name()));
        }

        @Override
        protected void renderWidget(GuiGraphics context, int mouseX, int mouseY, float ticks) {
            boolean shown = SeedConfig.get().isShown(type.name());
            int x = getX(), y = getY(), size = StructureType.ICON_SIZE;
            if (isHoveredOrFocused()) context.fill(x, y, x + width, y + ROW, 0x40FFFFFF);
            context.renderOutline(x + 4, y + 5, 10, 10, isHoveredOrFocused() ? 0xFFFFFFFF : 0xFFA0A0A0);
            if (shown) context.fill(x + 6, y + 7, x + 12, y + 13, 0xFF55FF55);
            RenderSystem.enableBlend();
            context.setColor(1, 1, 1, shown ? 1 : 0.38F);
            context.blit(StructureType.ICONS, x + 18, y + 2, 0, type.icon() * size, size, size,
                    size, size * StructureType.ICON_COUNT);
            context.setColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            int textEnd = Math.min(x + width - 2, x + 38 + font.width(getMessage()));
            renderScrollingString(context, font, getMessage(), x + 38, y, textEnd, y + ROW, shown ? 0xFFFFFFFF : 0xFF909090);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput builder) {
            builder.add(NarratedElementType.TITLE, CommonComponents.optionStatus(type.title(), SeedConfig.get().isShown(type.name())));
        }
    }
}
