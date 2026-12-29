package dev.tggamesyt.xaeroseedmap.mixin;

import com.mojang.brigadier.CommandDispatcher;
import dev.tggamesyt.xaeroseedmap.ClientCommands;
import dev.tggamesyt.xaeroseedmap.XaeroSeedMapClient;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
    @Shadow private CommandDispatcher<ClientSuggestionProvider> commands;

    @Inject(method = "handleCommands", at = @At("RETURN"))
    private void xaeroseedmap$addCommands(ClientboundCommandsPacket packet, CallbackInfo info) {
        ClientCommands.addTo(commands);
    }

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void xaeroseedmap$runCommand(String command, CallbackInfo info) {
        if (ClientCommands.run(command)) info.cancel();
    }

    /** At the end, as the start is on another thread. */
    @Inject(method = "handleSystemChat", at = @At("RETURN"))
    private void xaeroseedmap$readSeed(ClientboundSystemChatPacket packet, CallbackInfo info) {
        XaeroSeedMapClient.readSeed(packet.content());
    }
}
