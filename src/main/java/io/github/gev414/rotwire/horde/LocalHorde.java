package io.github.gev414.rotwire.horde;

import io.github.gev414.rotwire.city.CityZoneKey;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.UUID;

/** Durable controller state; physical zombies are a loaded-area projection. */
final class LocalHorde {

    private final UUID id;
    private final CityZoneKey sourceCity;
    private UUID targetPlayer;
    private BlockPos lastKnownPosition;
    private BlockPos anchorPosition;
    private int strength;
    private int confidenceTicks;
    private LocalHordePhase phase;
    private long searchEndsAt = -1L;
    private int materializationEpoch;
    private long lastMaterializedAt = Long.MIN_VALUE;
    @Nullable
    private CityZoneKey targetSettlement;
    private boolean advisorySent;

    LocalHorde(
            UUID id,
            CityZoneKey sourceCity,
            UUID targetPlayer,
            BlockPos origin,
            int strength,
            int confidenceTicks
    ) {
        this.id = id;
        this.sourceCity = sourceCity;
        this.targetPlayer = targetPlayer;
        this.lastKnownPosition = origin.immutable();
        this.anchorPosition = origin.immutable();
        this.strength = Math.max(1, strength);
        this.confidenceTicks = Math.max(1, confidenceTicks);
        this.phase = LocalHordePhase.TRACKING_PLAYER;
    }

    UUID id() {
        return id;
    }

    CityZoneKey sourceCity() {
        return sourceCity;
    }

    UUID targetPlayer() {
        return targetPlayer;
    }

    BlockPos lastKnownPosition() {
        return lastKnownPosition;
    }

    BlockPos anchorPosition() {
        return anchorPosition;
    }

    int strength() {
        return strength;
    }

    int confidenceTicks() {
        return confidenceTicks;
    }

    LocalHordePhase phase() {
        return phase;
    }

    long searchEndsAt() {
        return searchEndsAt;
    }

    int materializationEpoch() {
        return materializationEpoch;
    }

    long lastMaterializedAt() {
        return lastMaterializedAt;
    }

    @Nullable
    CityZoneKey targetSettlement() {
        return targetSettlement;
    }

    boolean advisorySent() {
        return advisorySent;
    }

    void hear(UUID player, BlockPos position, int maximumConfidence) {
        targetPlayer = player;
        lastKnownPosition = position.immutable();
        confidenceTicks = Math.max(1, maximumConfidence);
        phase = LocalHordePhase.TRACKING_PLAYER;
        searchEndsAt = -1L;
    }

    void see(BlockPos position, int maximumConfidence) {
        lastKnownPosition = position.immutable();
        confidenceTicks = Math.max(1, maximumConfidence);
    }

    void elapseConfidence(int ticks) {
        confidenceTicks = Math.max(0, confidenceTicks - Math.max(0, ticks));
    }

    void beginSearch(long endsAt) {
        phase = LocalHordePhase.SEARCHING;
        confidenceTicks = 0;
        searchEndsAt = endsAt;
    }

    void updateAnchor(BlockPos position) {
        anchorPosition = position.immutable();
    }

    int beginMaterialization(long now) {
        materializationEpoch++;
        lastMaterializedAt = now;
        return materializationEpoch;
    }

    void noteMaterialization(long now) {
        lastMaterializedAt = now;
    }

    boolean loseMember() {
        strength = Math.max(0, strength - 1);
        return strength == 0;
    }

    void targetSettlement(CityZoneKey cityZone) {
        targetSettlement = cityZone;
    }

    void clearTargetSettlement() {
        targetSettlement = null;
        advisorySent = false;
    }

    void markAdvisorySent() {
        advisorySent = true;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.put("sourceCity", sourceCity.save());
        tag.putUUID("targetPlayer", targetPlayer);
        tag.putLong("lastKnownPosition", lastKnownPosition.asLong());
        tag.putLong("anchorPosition", anchorPosition.asLong());
        tag.putInt("strength", strength);
        tag.putInt("confidenceTicks", confidenceTicks);
        tag.putString("phase", phase.name());
        tag.putLong("searchEndsAt", searchEndsAt);
        tag.putInt("materializationEpoch", materializationEpoch);
        tag.putLong("lastMaterializedAt", lastMaterializedAt);
        if (targetSettlement != null) {
            tag.put("targetSettlement", targetSettlement.save());
        }
        tag.putBoolean("advisorySent", advisorySent);
        return tag;
    }

    static LocalHorde load(CompoundTag tag) {
        LocalHorde horde = new LocalHorde(
                tag.getUUID("id"),
                CityZoneKey.load(tag.getCompound("sourceCity")),
                tag.getUUID("targetPlayer"),
                BlockPos.of(tag.getLong("lastKnownPosition")),
                Math.max(1, tag.getInt("strength")),
                Math.max(1, tag.getInt("confidenceTicks"))
        );
        horde.anchorPosition = tag.contains("anchorPosition")
                ? BlockPos.of(tag.getLong("anchorPosition"))
                : horde.lastKnownPosition;
        horde.phase = parsePhase(tag.getString("phase"));
        horde.confidenceTicks = Math.max(0, tag.getInt("confidenceTicks"));
        horde.searchEndsAt = tag.getLong("searchEndsAt");
        horde.materializationEpoch = Math.max(
                0,
                tag.getInt("materializationEpoch")
        );
        horde.lastMaterializedAt = tag.contains("lastMaterializedAt")
                ? tag.getLong("lastMaterializedAt")
                : Long.MIN_VALUE;
        if (tag.contains("targetSettlement")) {
            horde.targetSettlement = CityZoneKey.load(
                    tag.getCompound("targetSettlement")
            );
        }
        horde.advisorySent = tag.getBoolean("advisorySent");
        return horde;
    }

    private static LocalHordePhase parsePhase(String value) {
        try {
            return LocalHordePhase.valueOf(value);
        } catch (IllegalArgumentException exception) {
            return LocalHordePhase.TRACKING_PLAYER;
        }
    }
}
