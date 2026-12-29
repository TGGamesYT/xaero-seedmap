package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.gui.SeedMapScreen;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.lib.client.gui.ScreenBase;
import xaero.lib.client.gui.widget.Tooltip;
import xaero.map.gui.GuiMap;
import xaero.map.gui.GuiTexturedButton;

/** Adds the button to the world map. The map's own class is so big that NeoForge fails to load it once it was changed. */
@Mixin(ScreenBase.class)
abstract class ScreenBaseMixin extends Screen {
    private ScreenBaseMixin(Component title) {
        super(title);
    }

    /** Above Xaero's own buttons on the left. */
    @Inject(method = "init", at = @At("RETURN"))
    private void xaeroseedmap$addButton(CallbackInfo info) {
        if (!((Object) this instanceof GuiMap)) return;
        Tooltip tooltip = new Tooltip("gui.xaeroseedmap.settings.tooltip");
        addRenderableWidget(new GuiTexturedButton(0, height - 140, 20, 20, 0, 0, 16, 16, StructureType.ICONS.withPath("textures/icons/button.png"),
                button -> minecraft.gui.setScreen(new SeedMapScreen(this)), () -> tooltip, 256, 256));
    }
}
