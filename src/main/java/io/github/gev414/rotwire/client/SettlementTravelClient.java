package io.github.gev414.rotwire.client;

import io.github.gev414.rotwire.network.SettlementTravelOpenPayload;
import net.minecraft.client.Minecraft;

public final class SettlementTravelClient {

    public static void open(SettlementTravelOpenPayload payload) {
        Minecraft.getInstance().setScreen(new SettlementTravelScreen(payload));
    }

    private SettlementTravelClient() {
    }
}
