package io.github.gev414.rotwire.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-authoritative pressure and pursuit-horde tuning. */
public final class LocalHordeConfig {

    private static final ModConfigSpec.Builder BUILDER =
            new ModConfigSpec.Builder();

    public static ModConfigSpec SPEC;
    public static ModConfigSpec.BooleanValue ENABLED;
    public static ModConfigSpec.DoubleValue PRESSURE_THRESHOLD;
    public static ModConfigSpec.DoubleValue PRESSURE_PER_ATTENTION_BLOCK;
    public static ModConfigSpec.DoubleValue DANGER_PRESSURE_MULTIPLIER;
    public static ModConfigSpec.DoubleValue PRESSURE_DECAY_PER_MINUTE;
    public static ModConfigSpec.IntValue TRIGGER_COOLDOWN_TICKS;
    public static ModConfigSpec.IntValue TICK_INTERVAL_TICKS;
    public static ModConfigSpec.IntValue TRACKING_CONFIDENCE_TICKS;
    public static ModConfigSpec.IntValue SEARCH_DURATION_TICKS;
    public static ModConfigSpec.IntValue REMATERIALIZE_DELAY_TICKS;
    public static ModConfigSpec.IntValue BASE_GROUP_SIZE;
    public static ModConfigSpec.IntValue GROUP_SIZE_PER_DANGER_LEVEL;
    public static ModConfigSpec.IntValue MAXIMUM_GROUP_SIZE;
    public static ModConfigSpec.IntValue MINIMUM_SPAWN_DISTANCE;
    public static ModConfigSpec.IntValue MAXIMUM_SPAWN_DISTANCE;
    public static ModConfigSpec.IntValue SPAWN_POSITION_ATTEMPTS;
    public static ModConfigSpec.IntValue CAMP_CAPTURE_RADIUS;
    public static ModConfigSpec.IntValue CAMP_ADVISORY_RADIUS;
    public static ModConfigSpec.IntValue CAMP_WARNING_RADIUS;

    public static void initialize() {
        if (SPEC != null) {
            return;
        }

        BUILDER.comment(
                "Event-driven city hordes. Loud activity raises persistent",
                "local pressure instead of relying on a global day timer."
        ).push("localHordes");

        ENABLED = BUILDER
                .comment("Enable city pressure and pursuit hordes.")
                .define("enabled", true);

        BUILDER.push("pressure");
        PRESSURE_THRESHOLD = BUILDER
                .comment("Pressure required to form a pursuit horde.")
                .defineInRange("threshold", 100.0D, 1.0D, 1_000_000.0D);
        PRESSURE_PER_ATTENTION_BLOCK = BUILDER
                .comment(
                        "Pressure added per block of an attention event's",
                        "weather-adjusted range. At the default, sustained",
                        "unsuppressed fire needs roughly 30-40 rapid shots."
                )
                .defineInRange(
                        "gainPerAttentionBlock",
                        0.035D,
                        0.0D,
                        1_000.0D
                );
        DANGER_PRESSURE_MULTIPLIER = BUILDER
                .comment(
                        "Additional pressure multiplier per city danger level.",
                        "0.05 means danger four produces 20% more pressure."
                )
                .defineInRange(
                        "dangerGainMultiplierPerLevel",
                        0.05D,
                        0.0D,
                        100.0D
                );
        PRESSURE_DECAY_PER_MINUTE = BUILDER
                .comment(
                        "Pressure removed per real-time minute while quiet.",
                        "The default drains a full threshold in 30 seconds."
                )
                .defineInRange(
                        "quietDecayPerMinute",
                        200.0D,
                        0.0D,
                        100_000.0D
                );
        TRIGGER_COOLDOWN_TICKS = BUILDER
                .comment(
                        "City cooldown after a horde resolves or reaches a siege."
                )
                .defineInRange("cooldownTicks", 24_000, 0, 2_400_000);
        BUILDER.pop();

        BUILDER.push("pursuit");
        TICK_INTERVAL_TICKS = BUILDER
                .comment("Ticks between pursuit-controller updates.")
                .defineInRange("tickInterval", 20, 1, 200);
        TRACKING_CONFIDENCE_TICKS = BUILDER
                .comment(
                        "Quiet time without visual contact before a horde loses",
                        "the player's live position and searches the last known area."
                )
                .defineInRange("trackingConfidenceTicks", 1_200, 20, 72_000);
        SEARCH_DURATION_TICKS = BUILDER
                .comment("Ticks spent searching the last known area before dispersing.")
                .defineInRange("searchDurationTicks", 1_200, 20, 144_000);
        REMATERIALIZE_DELAY_TICKS = BUILDER
                .comment(
                        "Minimum delay before a still-confident logical horde can",
                        "materialize near its last known target after all members unload."
                )
                .defineInRange("rematerializeDelayTicks", 200, 20, 72_000);
        BASE_GROUP_SIZE = BUILDER
                .comment("Pursuit-horde size at city danger zero.")
                .defineInRange("baseGroupSize", 8, 1, 256);
        GROUP_SIZE_PER_DANGER_LEVEL = BUILDER
                .comment("Additional horde members per city danger level.")
                .defineInRange("groupSizePerDangerLevel", 1, 0, 64);
        MAXIMUM_GROUP_SIZE = BUILDER
                .comment("Hard cap for one pursuit horde.")
                .defineInRange("maximumGroupSize", 24, 1, 512);
        MINIMUM_SPAWN_DISTANCE = BUILDER
                .comment("Minimum horizontal materialization distance from the target.")
                .defineInRange("minimumSpawnDistance", 48, 16, 256);
        MAXIMUM_SPAWN_DISTANCE = BUILDER
                .comment("Maximum horizontal materialization distance from the target.")
                .defineInRange("maximumSpawnDistance", 72, 16, 384);
        SPAWN_POSITION_ATTEMPTS = BUILDER
                .comment("Surface positions tested for each horde member.")
                .defineInRange("spawnPositionAttempts", 24, 1, 256);
        BUILDER.pop();

        BUILDER.push("settlementHandoff");
        CAMP_CAPTURE_RADIUS = BUILDER
                .comment(
                        "Distance at which a pursued player exposes an operational",
                        "camp as a possible horde destination."
                )
                .defineInRange("captureRadius", 64, 8, 256);
        CAMP_ADVISORY_RADIUS = BUILDER
                .comment("Horde distance that produces an early radio advisory.")
                .defineInRange("advisoryRadius", 192, 32, 512);
        CAMP_WARNING_RADIUS = BUILDER
                .comment(
                        "Horde distance that commits it to the settlement and",
                        "starts the existing siege warning state."
                )
                .defineInRange("warningRadius", 128, 16, 384);
        BUILDER.pop();

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static int minimumSpawnDistance() {
        return Math.min(
                MINIMUM_SPAWN_DISTANCE.get(),
                MAXIMUM_SPAWN_DISTANCE.get()
        );
    }

    public static int maximumSpawnDistance() {
        return Math.max(
                MINIMUM_SPAWN_DISTANCE.get(),
                MAXIMUM_SPAWN_DISTANCE.get()
        );
    }

    private LocalHordeConfig() {
    }
}
