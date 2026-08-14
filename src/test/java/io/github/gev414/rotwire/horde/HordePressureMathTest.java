package io.github.gev414.rotwire.horde;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HordePressureMathTest {

    @Test
    void unsuppressedFireBuildsPressureMuchFasterThanSuppressedFire() {
        assertEquals(3.36D, HordePressureMath.gain(
                96.0D,
                0,
                0.035D,
                0.05D
        ), 0.000_001D);
        assertEquals(0.42D, HordePressureMath.gain(
                12.0D,
                0,
                0.035D,
                0.05D
        ), 0.000_001D);
    }

    @Test
    void cityDangerAmplifiesPressureWithoutChangingTheNoiseEvent() {
        assertEquals(4.032D, HordePressureMath.gain(
                96.0D,
                4,
                0.035D,
                0.05D
        ), 0.000_001D);
    }

    @Test
    void halfAMinuteOfQuietClearsAFullPressureMeter() {
        assertEquals(0.0D, HordePressureMath.decay(
                100.0D,
                600L,
                200.0D
        ));
    }

    @Test
    void onlyAConcentratedUnsuppressedBurstCrossesTheThreshold() {
        double oneShot = HordePressureMath.gain(
                96.0D,
                0,
                0.035D,
                0.05D
        );
        double defensiveBurstAfterQuiet = HordePressureMath.decay(
                oneShot * 15.0D,
                600L,
                200.0D
        );
        double fortyShotsOverEightSeconds = HordePressureMath.decay(
                oneShot * 40.0D,
                160L,
                200.0D
        );

        assertEquals(0.0D, defensiveBurstAfterQuiet);
        assertEquals(107.733_333D, fortyShotsOverEightSeconds, 0.000_001D);
    }

    @Test
    void hordeSizeScalesWithDangerAndHonorsItsHardCap() {
        assertEquals(8, HordePressureMath.groupSize(0, 8, 1, 24));
        assertEquals(12, HordePressureMath.groupSize(4, 8, 1, 24));
        assertEquals(24, HordePressureMath.groupSize(100, 8, 1, 24));
    }
}
