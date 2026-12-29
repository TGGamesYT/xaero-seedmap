package dev.tggamesyt.xaeroseedmap.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import xaero.lib.client.gui.ISettingEntry;

import java.util.List;

/** The mod's settings in a popup over the world map. */
public final class SeedMapScreen extends PopupScreen {
    private static final int ROW = 24;

    public SeedMapScreen(Screen map) {
        super(map, map, Component.translatable("gui.xaeroseedmap.title"));
    }

    @Override
    protected void init() {
        super.init();
        List<ISettingEntry> entries = SeedSettings.popupEntries();
        int columnWidth = Math.min(200, (width - 4 * PADDING) / 2), rows = (entries.size() + 1) / 2;
        setSize(2 * columnWidth + 3 * PADDING, rows * ROW + 48);
        for (int i = 0; i < entries.size(); i++) {
            addRenderableWidget(entries.get(i).createWidget(left + PADDING + i % 2 * (columnWidth + PADDING), top + 20 + i / 2 * ROW, columnWidth));
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> goBack()).bounds(width / 2 - 50, top + panelHeight - 26, 100, 20).build());
    }
}
