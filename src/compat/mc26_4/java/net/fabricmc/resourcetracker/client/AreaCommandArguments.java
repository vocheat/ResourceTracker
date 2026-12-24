package net.fabricmc.resourcetracker.client;

import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.arguments.IntegerArgument;

/** Minecraft 26.4 serializes command arguments; Brigadier integer types crash on world load. */
final class AreaCommandArguments {
    private AreaCommandArguments() { }

    static RequiredArgumentBuilder<FabricClientCommandSource, Integer> integer(String name) {
        return RequiredArgumentBuilder.argument(name, IntegerArgument.integer());
    }

    static RequiredArgumentBuilder<FabricClientCommandSource, Integer> integer(String name, int min, int max) {
        return RequiredArgumentBuilder.argument(name, IntegerArgument.integer(min, max));
    }

    static int getInteger(CommandContext<FabricClientCommandSource> context, String name) {
        return IntegerArgument.getInteger(context, name);
    }
}
