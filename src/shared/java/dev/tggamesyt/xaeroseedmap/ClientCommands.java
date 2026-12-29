package dev.tggamesyt.xaeroseedmap;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.world.level.levelgen.WorldOptions;

/** Commands that are never sent to the server. */
public final class ClientCommands {
    private static final CommandDispatcher<Object> OWN = new CommandDispatcher<>();

    static {
        addTo(OWN);
    }

    private ClientCommands() {}

    /** Runs a command without its slash. Returns false if it isn't one of these. */
    public static boolean run(String command) {
        if (OWN.getRoot().getChild(command.split(" ", 2)[0]) == null) return false;
        try {
            OWN.execute(command, command);
        } catch (CommandSyntaxException e) {
            error(ComponentUtils.fromMessage(e.getRawMessage()));
        }
        return true;
    }

    /** @param dispatcher also that of the server's commands, as the game completes what is typed with it */
    public static <S> void addTo(CommandDispatcher<S> dispatcher) {
        dispatcher.register(ClientCommands.<S>literal("setmapseed").then(ClientCommands.<S, String>argument("seed", StringArgumentType.greedyString()).executes(context -> {
            WorldOptions.parseSeed(StringArgumentType.getString(context, "seed")).ifPresent(XaeroSeedMapClient::setSeed);
            return 1;
        })));
        dispatcher.register(ClientCommands.<S>literal("showstructureonmap").then(ClientCommands.<S, String>argument("structure", StringArgumentType.string()).suggests((context, builder) -> {
            for (StructureType type : StructureType.all()) {
                String name = type.name().contains(":") ? '"' + type.name() + '"' : type.name();
                if (name.startsWith(builder.getRemaining())) builder.suggest(name);
            }
            return builder.buildFuture();
        }).then(ClientCommands.<S, Boolean>argument("shown", BoolArgumentType.bool()).executes(context -> {
            show(StringArgumentType.getString(context, "structure"), BoolArgumentType.getBool(context, "shown"));
            return 1;
        }))));
    }

    private static void show(String name, boolean shown) {
        for (StructureType type : StructureType.all()) {
            if (!type.name().equals(name)) continue;
            SeedConfig.get().setShown(name, shown);
            XaeroSeedMapClient.say(Component.translatable("gui.xaeroseedmap." + (shown ? "shown" : "hidden"), type.title()));
            return;
        }
        error(Component.translatable("gui.xaeroseedmap.unknown_structure", name));
    }

    private static void error(Component message) {
        XaeroSeedMapClient.say(message.copy().withStyle(ChatFormatting.RED));
    }

    private static <S> LiteralArgumentBuilder<S> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static <S, T> RequiredArgumentBuilder<S, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }
}
