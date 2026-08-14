package io.github.gev414.rotwire.horde;

/** Pure balance math shared by the runtime and unit tests. */
public final class HordePressureMath {

    public static double gain(
            double attentionRange,
            int dangerLevel,
            double pressurePerBlock,
            double dangerMultiplierPerLevel
    ) {
        double range = Math.max(0.0D, attentionRange);
        int danger = Math.max(0, dangerLevel);
        double base = range * Math.max(0.0D, pressurePerBlock);
        return base * (1.0D + danger
                * Math.max(0.0D, dangerMultiplierPerLevel));
    }

    public static double decay(
            double pressure,
            long elapsedTicks,
            double decayPerMinute
    ) {
        double elapsedMinutes = Math.max(0L, elapsedTicks) / 1_200.0D;
        return Math.max(
                0.0D,
                pressure - elapsedMinutes * Math.max(0.0D, decayPerMinute)
        );
    }

    public static int groupSize(
            int dangerLevel,
            int baseSize,
            int perDangerLevel,
            int maximum
    ) {
        long proposed = Math.max(1, baseSize)
                + (long) Math.max(0, dangerLevel)
                * Math.max(0, perDangerLevel);
        return (int) Math.clamp(proposed, 1L, Math.max(1, maximum));
    }

    private HordePressureMath() {
    }
}
