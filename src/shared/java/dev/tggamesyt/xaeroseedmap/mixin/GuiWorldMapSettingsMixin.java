package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.gui.SeedSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.lib.client.gui.GuiSettings;
import xaero.lib.client.gui.ISettingEntry;
import xaero.lib.client.gui.config.context.IEditConfigScreenContext;
import xaero.map.gui.GuiWorldMapSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

@Mixin(GuiWorldMapSettings.class)
abstract class GuiWorldMapSettingsMixin extends GuiSettings {
    private GuiWorldMapSettingsMixin(Component title, Screen back, Screen escape, boolean confirm) {
        super(title, back, escape, confirm);
    }

    @Inject(method = "<init>(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/screens/Screen;Lxaero/lib/client/gui/config/context/IEditConfigScreenContext;)V", at = @At("RETURN"))
    private void xaeroseedmap$addEntries(Screen parent, Screen escape, IEditConfigScreenContext context, CallbackInfo info) {
        if (!context.isClientSide()) return;
        List<ISettingEntry> all = new ArrayList<>(Arrays.asList(entries));
        all.addAll(2, SeedSettings.mainEntries()); // below the profile's own two
        entries = all.toArray(ISettingEntry[]::new);
    }
}
