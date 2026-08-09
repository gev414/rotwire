package io.github.gev414.rotwire.settlement;

/**
 * Pure settlement fast-travel rules shared by discovery and execution.
 */
public final class SettlementTravelRules {

    public static boolean isEligible(
            SettlementSnapshot settlement,
            int minimumPopulation
    ) {
        return settlement.hasUpgrade(SettlementUpgrade.CAMP_HUB)
                && !settlement.name().isEmpty()
                && settlement.population() >= Math.max(1, minimumPopulation)
                && !settlement.primaryRadioDestroyed()
                && settlement.siegeState() != SettlementSiegeState.WARNING
                && settlement.siegeState() != SettlementSiegeState.ACTIVE;
    }

    public static int rationCost(
            double horizontalDistance,
            int baseCost,
            int distancePerStep,
            int costPerStep
    ) {
        long safeDistance = (long) Math.floor(Math.max(0.0D, horizontalDistance));
        long steps = safeDistance / Math.max(1, distancePerStep);
        long base = Math.max(0, baseCost);
        long perStep = Math.max(0L, costPerStep);
        if (base >= Integer.MAX_VALUE
                || (perStep > 0L
                && steps > (Integer.MAX_VALUE - base) / perStep)) {
            return Integer.MAX_VALUE;
        }
        return (int) (base + steps * perStep);
    }

    private SettlementTravelRules() {
    }
}
