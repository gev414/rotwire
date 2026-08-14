package io.github.gev414.rotwire.horde;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.Optional;

/** Permission-gated local-pressure diagnostics for balance testing. */
public final class LocalHordeCommands {

    public static LiteralArgumentBuilder<CommandSourceStack> branch() {
        return Commands.literal("horde")
                .then(Commands.literal("status").executes(
                        LocalHordeCommands::status
                ));
    }

    private static int status(
            CommandContext<CommandSourceStack> context
    ) {
        CommandSourceStack source = context.getSource();
        Optional<LocalHordeManager.Status> status = LocalHordeManager.status(
                source.getLevel(),
                net.minecraft.core.BlockPos.containing(source.getPosition())
        );
        if (status.isEmpty()) {
            source.sendFailure(Component.translatable(
                    "commands.rotwire.horde.status.unmapped"
            ));
            return 0;
        }
        LocalHordeManager.Status value = status.get();
        source.sendSuccess(
                () -> Component.translatable(
                        "commands.rotwire.horde.status",
                        String.format(Locale.ROOT, "%.1f", value.pressure()),
                        String.format(Locale.ROOT, "%.1f", value.threshold()),
                        value.cooldownTicks(),
                        value.phase(),
                        value.strength(),
                        value.confidenceTicks()
                ),
                false
        );
        return 1;
    }

    private LocalHordeCommands() {
    }
}
