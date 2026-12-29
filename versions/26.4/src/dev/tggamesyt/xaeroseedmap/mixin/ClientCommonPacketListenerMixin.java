package dev.tggamesyt.xaeroseedmap.mixin;

import dev.tggamesyt.xaeroseedmap.ClientCommands;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientCommonPacketListenerMixin {
    @Shadow protected SuggestionBox commandSuggestions;

    /** So that the game completes them in the chat. */
    @Inject(method = "handleCommands", at = @At("RETURN"))
    private void xaeroseedmap$addCommands(ClientboundCommandsPacket packet, CallbackInfo info) {
        ClientCommands.addTo(((CommandBoxAccessor) commandSuggestions).xaeroseedmap$getDispatcher());
    }
}
