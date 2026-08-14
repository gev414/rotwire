package io.github.gev414.rotwire.horde;

import io.github.gev414.rotwire.Rotwire;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.smileycorp.hordes.config.HordeEventConfig;

/** Keeps The Hordes' infection domain while retiring its calendar invasion. */
public final class HordeEventCompatibility {

    public static void onServerAboutToStart(ServerAboutToStartEvent event) {
        if (!HordeEventConfig.enableHordeEvent.get()) {
            return;
        }
        HordeEventConfig.enableHordeEvent.set(false);
        Rotwire.LOGGER.info(
                "Disabled The Hordes' scheduled event; infection remains active"
        );
    }

    private HordeEventCompatibility() {
    }
}
