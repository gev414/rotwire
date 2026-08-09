package io.github.gev414.rotwire.stealth;

/**
 * Pure bounds for player-created investigation cues.
 */
public final class AttentionRules {

    public static final double MAX_BLOCK_BREAK_RANGE = 4.0D;

    public static double blockBreakRange(double configuredRange) {
        return Math.clamp(
                configuredRange,
                0.0D,
                MAX_BLOCK_BREAK_RANGE
        );
    }

    private AttentionRules() {
    }
}
