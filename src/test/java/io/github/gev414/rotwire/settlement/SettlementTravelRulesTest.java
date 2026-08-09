package io.github.gev414.rotwire.settlement;

import io.github.gev414.rotwire.city.CityZoneKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlementTravelRulesTest {

    @Test
    void threeLivingSurvivorsUnlockTravelWithoutFastTravelUpgrade() {
        SettlementSnapshot settlement = snapshot(
                3,
                SettlementUpgrade.CAMP_HUB.mask(),
                SettlementSiegeState.CALM,
                false
        );

        assertTrue(SettlementTravelRules.isEligible(settlement, 3));
        assertFalse(settlement.hasUpgrade(SettlementUpgrade.FAST_TRAVEL));
    }

    @Test
    void populationHubPrimaryAndSiegeStateRemainAuthoritative() {
        assertFalse(SettlementTravelRules.isEligible(snapshot(
                2, SettlementUpgrade.CAMP_HUB.mask(),
                SettlementSiegeState.CALM, false
        ), 3));
        assertFalse(SettlementTravelRules.isEligible(snapshot(
                3, 0, SettlementSiegeState.CALM, false
        ), 3));
        assertFalse(SettlementTravelRules.isEligible(snapshot(
                3, SettlementUpgrade.CAMP_HUB.mask(),
                SettlementSiegeState.WARNING, false
        ), 3));
        assertFalse(SettlementTravelRules.isEligible(snapshot(
                3, SettlementUpgrade.CAMP_HUB.mask(),
                SettlementSiegeState.ACTIVE, false
        ), 3));
        assertFalse(SettlementTravelRules.isEligible(snapshot(
                3, SettlementUpgrade.CAMP_HUB.mask(),
                SettlementSiegeState.CALM, true
        ), 3));
        assertTrue(SettlementTravelRules.isEligible(snapshot(
                3, SettlementUpgrade.CAMP_HUB.mask(),
                SettlementSiegeState.RECOVERY, false
        ), 3));
    }

    @Test
    void rationCostUsesCompleteDistanceStepsAndSaturates() {
        assertEquals(10, SettlementTravelRules.rationCost(
                999.9D, 10, 1_000, 5
        ));
        assertEquals(15, SettlementTravelRules.rationCost(
                1_000.0D, 10, 1_000, 5
        ));
        assertEquals(20, SettlementTravelRules.rationCost(
                2_750.0D, 10, 1_000, 5
        ));
        assertEquals(Integer.MAX_VALUE, SettlementTravelRules.rationCost(
                Double.MAX_VALUE,
                Integer.MAX_VALUE,
                1,
                Integer.MAX_VALUE
        ));
    }

    private static SettlementSnapshot snapshot(
            int population,
            int upgradeMask,
            SettlementSiegeState siegeState,
            boolean primaryDestroyed
    ) {
        return new SettlementSnapshot(
                UUID.randomUUID(),
                new CityZoneKey(
                        ResourceLocation.parse("minecraft:overworld"),
                        0,
                        0,
                        false
                ),
                "Northbridge",
                BlockPos.ZERO,
                UUID.randomUUID(),
                population,
                0,
                0,
                0,
                100,
                1,
                0,
                0,
                0,
                upgradeMask,
                siegeState,
                0L,
                1,
                1,
                1,
                primaryDestroyed
        );
    }
}
