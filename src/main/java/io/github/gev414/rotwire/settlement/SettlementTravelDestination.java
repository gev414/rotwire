package io.github.gev414.rotwire.settlement;

import io.github.gev414.rotwire.city.CityZoneKey;
import net.minecraft.core.BlockPos;

import java.util.UUID;

/**
 * Server-side travel-network view of one fixed primary Camp Radio.
 */
public record SettlementTravelDestination(
        UUID settlementId,
        CityZoneKey cityZone,
        String name,
        BlockPos primaryRadioPosition,
        BlockPos campCenter,
        int campRadius,
        int population,
        int rations
) {
}
