package io.github.gev414.rotwire.horde;

import io.github.gev414.rotwire.city.CityZoneKey;
import io.github.gev414.rotwire.config.LocalHordeConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistent per-city pressure and logical pursuit-horde controllers. */
final class LocalHordeSavedData extends SavedData {

    private static final String FILE_NAME = "rotwire_local_hordes";
    private static final Factory<LocalHordeSavedData> FACTORY =
            new Factory<>(
                    LocalHordeSavedData::new,
                    LocalHordeSavedData::load,
                    DataFixTypes.LEVEL
            );

    private final Map<CityZoneKey, PressureEntry> pressures =
            new LinkedHashMap<>();
    private final Map<UUID, LocalHorde> hordes = new LinkedHashMap<>();

    static LocalHordeSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                FACTORY,
                FILE_NAME
        );
    }

    PressureUpdate addAttention(
            CityZoneKey city,
            UUID player,
            BlockPos position,
            int dangerLevel,
            double attentionRange,
            long now
    ) {
        PressureEntry entry = pressures.computeIfAbsent(
                city,
                ignored -> new PressureEntry(now)
        );
        entry.decay(now);

        LocalHorde active = entry.activeHorde == null
                ? null
                : hordes.get(entry.activeHorde);
        if (active != null) {
            active.hear(
                    player,
                    position,
                    LocalHordeConfig.TRACKING_CONFIDENCE_TICKS.get()
            );
            setDirty();
            return new PressureUpdate(entry.pressure, Optional.empty());
        }
        entry.activeHorde = null;

        double gain = HordePressureMath.gain(
                attentionRange,
                dangerLevel,
                LocalHordeConfig.PRESSURE_PER_ATTENTION_BLOCK.get(),
                LocalHordeConfig.DANGER_PRESSURE_MULTIPLIER.get()
        );
        double threshold = LocalHordeConfig.PRESSURE_THRESHOLD.get();
        entry.pressure += gain;

        if (now < entry.cooldownUntil) {
            entry.pressure = Math.min(entry.pressure, threshold * 0.5D);
            setDirty();
            return new PressureUpdate(entry.pressure, Optional.empty());
        }
        if (entry.pressure < threshold) {
            setDirty();
            return new PressureUpdate(entry.pressure, Optional.empty());
        }

        int strength = HordePressureMath.groupSize(
                dangerLevel,
                LocalHordeConfig.BASE_GROUP_SIZE.get(),
                LocalHordeConfig.GROUP_SIZE_PER_DANGER_LEVEL.get(),
                LocalHordeConfig.MAXIMUM_GROUP_SIZE.get()
        );
        LocalHorde horde = new LocalHorde(
                UUID.randomUUID(),
                city,
                player,
                position,
                strength,
                LocalHordeConfig.TRACKING_CONFIDENCE_TICKS.get()
        );
        hordes.put(horde.id(), horde);
        entry.activeHorde = horde.id();
        entry.pressure = 0.0D;
        setDirty();
        return new PressureUpdate(0.0D, Optional.of(horde));
    }

    List<LocalHorde> hordes() {
        return new ArrayList<>(hordes.values());
    }

    Optional<LocalHorde> find(UUID id) {
        return Optional.ofNullable(hordes.get(id));
    }

    StatusSnapshot status(CityZoneKey city, long now) {
        PressureEntry entry = pressures.get(city);
        if (entry == null) {
            return new StatusSnapshot(0.0D, 0L, Optional.empty());
        }
        double previous = entry.pressure;
        entry.decay(now);
        if (entry.pressure != previous) {
            setDirty();
        }
        LocalHorde active = entry.activeHorde == null
                ? null
                : hordes.get(entry.activeHorde);
        return new StatusSnapshot(
                entry.pressure,
                Math.max(0L, entry.cooldownUntil - now),
                Optional.ofNullable(active)
        );
    }

    void touch() {
        setDirty();
    }

    Optional<LocalHorde> memberDied(UUID hordeId, long now) {
        LocalHorde horde = hordes.get(hordeId);
        if (horde == null) {
            return Optional.empty();
        }
        if (horde.loseMember()) {
            resolve(horde, now);
            return Optional.of(horde);
        } else {
            setDirty();
            return Optional.empty();
        }
    }

    void resolve(LocalHorde horde, long now) {
        if (hordes.remove(horde.id()) == null) {
            return;
        }
        PressureEntry entry = pressures.computeIfAbsent(
                horde.sourceCity(),
                ignored -> new PressureEntry(now)
        );
        if (horde.id().equals(entry.activeHorde)) {
            entry.activeHorde = null;
        }
        entry.pressure = 0.0D;
        entry.lastUpdatedAt = now;
        entry.cooldownUntil = now
                + LocalHordeConfig.TRIGGER_COOLDOWN_TICKS.get();
        setDirty();
    }

    @Override
    public CompoundTag save(
            CompoundTag tag,
            HolderLookup.Provider registries
    ) {
        ListTag savedPressures = new ListTag();
        for (Map.Entry<CityZoneKey, PressureEntry> item
                : pressures.entrySet()) {
            CompoundTag saved = item.getValue().save();
            saved.put("city", item.getKey().save());
            savedPressures.add(saved);
        }
        tag.put("pressures", savedPressures);

        ListTag savedHordes = new ListTag();
        for (LocalHorde horde : hordes.values()) {
            savedHordes.add(horde.save());
        }
        tag.put("hordes", savedHordes);
        return tag;
    }

    private static LocalHordeSavedData load(
            CompoundTag tag,
            HolderLookup.Provider registries
    ) {
        LocalHordeSavedData data = new LocalHordeSavedData();
        ListTag savedPressures = tag.getList(
                "pressures",
                Tag.TAG_COMPOUND
        );
        for (int index = 0; index < savedPressures.size(); index++) {
            CompoundTag saved = savedPressures.getCompound(index);
            try {
                data.pressures.put(
                        CityZoneKey.load(saved.getCompound("city")),
                        PressureEntry.load(saved)
                );
            } catch (RuntimeException ignored) {
                // Keep valid city pressure entries when one is malformed.
            }
        }

        ListTag savedHordes = tag.getList("hordes", Tag.TAG_COMPOUND);
        for (int index = 0; index < savedHordes.size(); index++) {
            try {
                LocalHorde horde = LocalHorde.load(
                        savedHordes.getCompound(index)
                );
                data.hordes.put(horde.id(), horde);
            } catch (RuntimeException ignored) {
                // Keep valid horde controllers when one is malformed.
            }
        }
        data.pressures.values().forEach(entry -> {
            if (entry.activeHorde != null
                    && !data.hordes.containsKey(entry.activeHorde)) {
                entry.activeHorde = null;
            }
        });
        return data;
    }

    record PressureUpdate(
            double pressure,
            Optional<LocalHorde> triggeredHorde
    ) {
    }

    record StatusSnapshot(
            double pressure,
            long cooldownTicks,
            Optional<LocalHorde> activeHorde
    ) {
    }

    private static final class PressureEntry {
        private double pressure;
        private long lastUpdatedAt;
        private long cooldownUntil;
        private UUID activeHorde;

        PressureEntry(long now) {
            lastUpdatedAt = now;
        }

        void decay(long now) {
            pressure = HordePressureMath.decay(
                    pressure,
                    Math.max(0L, now - lastUpdatedAt),
                    LocalHordeConfig.PRESSURE_DECAY_PER_MINUTE.get()
            );
            lastUpdatedAt = now;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putDouble("pressure", pressure);
            tag.putLong("lastUpdatedAt", lastUpdatedAt);
            tag.putLong("cooldownUntil", cooldownUntil);
            if (activeHorde != null) {
                tag.putUUID("activeHorde", activeHorde);
            }
            return tag;
        }

        static PressureEntry load(CompoundTag tag) {
            PressureEntry entry = new PressureEntry(
                    tag.getLong("lastUpdatedAt")
            );
            entry.pressure = Math.max(0.0D, tag.getDouble("pressure"));
            entry.cooldownUntil = tag.getLong("cooldownUntil");
            if (tag.hasUUID("activeHorde")) {
                entry.activeHorde = tag.getUUID("activeHorde");
            }
            return entry;
        }
    }
}
