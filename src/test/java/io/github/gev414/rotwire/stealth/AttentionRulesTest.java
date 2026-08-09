package io.github.gev414.rotwire.stealth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AttentionRulesTest {

    @Test
    void blockBreakingIsAlwaysLimitedToFourBlocks() {
        assertEquals(4.0D, AttentionRules.blockBreakRange(20.0D));
        assertEquals(4.0D, AttentionRules.blockBreakRange(4.0D));
        assertEquals(2.5D, AttentionRules.blockBreakRange(2.5D));
        assertEquals(0.0D, AttentionRules.blockBreakRange(-5.0D));
    }
}
