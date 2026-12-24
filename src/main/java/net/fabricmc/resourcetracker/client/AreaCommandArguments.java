package net.fabricmc.resourcetracker.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** Integer command arguments; a profile whose game serializes arguments overrides this class. */
final class AreaCommandArguments {
    private AreaCommandArguments() { }

    static RequiredArgumentBuilder<FabricClientCommandSource, Integer> integer(String name) {
        return RequiredArgumentBuilder.argument(name, IntegerArgumentType.integer());
    }

    static RequiredArgumentBuilder<FabricClientCommandSource, Integer> integer(String name, int min, int max) {
        return RequiredArgumentBuilder.argument(name, IntegerArgumentType.integer(min, max));
    }

    static int getInteger(CommandContext<FabricClientCommandSource> context, String name) {
        return IntegerArgumentType.getInteger(context, name);
    }
}
