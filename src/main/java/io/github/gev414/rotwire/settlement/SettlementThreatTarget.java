package io.github.gev414.rotwire.settlement;

import io.github.gev414.rotwire.city.CityZoneKey;
import net.minecraft.core.BlockPos;

import java.util.UUID;

/** Operational camp that can receive an approaching pursuit horde. */
public record SettlementThreatTarget(
        UUID settlementId,
        CityZoneKey cityZone,
        BlockPos campCenter
) {
}
