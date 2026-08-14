package io.github.gev414.rotwire.horde;

import io.github.gev414.rotwire.city.CityZoneKey;
import io.github.gev414.rotwire.city.CityZoneManager;
import io.github.gev414.rotwire.city.CityZoneSavedData;
import io.github.gev414.rotwire.config.LocalHordeConfig;
import io.github.gev414.rotwire.mob.ai.CoordinatedHostileAi;
import io.github.gev414.rotwire.settlement.SettlementManager;
import io.github.gev414.rotwire.settlement.SettlementThreatTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Connects attention events, persistent city pressure, pursuit and sieges. */
public final class LocalHordeManager {

    public static final String HORDE_ID_TAG = "rotwireLocalHorde";
    public static final String MATERIALIZATION_EPOCH_TAG =
            "rotwireLocalHordeEpoch";

    private static int ticksUntilUpdate;

    public static void recordAttention(
            ServerLevel level,
            Vec3 position,
            ServerPlayer source,
            double effectiveRange
    ) {
        if (!LocalHordeConfig.ENABLED.get() || effectiveRange <= 0.0D) {
            return;
        }
        BlockPos blockPosition = BlockPos.containing(position);
        Optional<CityZoneKey> city = CityZoneManager.zoneAt(
                level,
                blockPosition.getX() >> 4,
                blockPosition.getZ() >> 4
        );
        if (city.isEmpty()) {
            return;
        }
        int danger = CityZoneManager.status(
                level.getServer(),
                city.get()
        ).map(CityZoneSavedData.ZoneStatus::dangerLevel).orElse(0);

        LocalHordeSavedData.PressureUpdate update =
                LocalHordeSavedData.get(level.getServer()).addAttention(
                        city.get(),
                        source.getUUID(),
                        blockPosition,
                        danger,
                        effectiveRange,
                        level.getGameTime()
        );
        update.triggeredHorde().ifPresent(horde -> {
            notify(source, "message.rotwire.horde.drawn");
            materialize(level, horde, source, List.of());
        });
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (!LocalHordeConfig.ENABLED.get()) {
            return;
        }
        if (ticksUntilUpdate > 0) {
            ticksUntilUpdate--;
            return;
        }
        int interval = LocalHordeConfig.TICK_INTERVAL_TICKS.get();
        ticksUntilUpdate = Math.max(0, interval - 1);

        MinecraftServer server = event.getServer();
        LocalHordeSavedData data = LocalHordeSavedData.get(server);
        for (LocalHorde horde : data.hordes()) {
            ServerLevel level = levelFor(server, horde.sourceCity());
            if (level != null) {
                tickHorde(level, data, horde, interval);
            }
        }
    }

    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled()
                || !(event.getEntity() instanceof Zombie zombie)
                || !(zombie.level() instanceof ServerLevel level)
                || !zombie.getPersistentData().hasUUID(HORDE_ID_TAG)) {
            return;
        }
        LocalHordeSavedData.get(level.getServer()).memberDied(
                zombie.getPersistentData().getUUID(HORDE_ID_TAG),
                level.getGameTime()
        ).ifPresent(horde -> notifyTarget(
                level,
                horde,
                "message.rotwire.horde.neutralized"
        ));
    }

    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Zombie zombie)
                || !zombie.getPersistentData().hasUUID(HORDE_ID_TAG)) {
            return;
        }
        UUID id = zombie.getPersistentData().getUUID(HORDE_ID_TAG);
        int epoch = zombie.getPersistentData().getInt(
                MATERIALIZATION_EPOCH_TAG
        );
        Optional<LocalHorde> horde = LocalHordeSavedData
                .get(level.getServer())
                .find(id);
        if (horde.isEmpty()
                || horde.get().materializationEpoch() != epoch) {
            event.setCanceled(true);
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        ticksUntilUpdate = 0;
    }

    public static Optional<Status> status(
            ServerLevel level,
            BlockPos position
    ) {
        Optional<CityZoneKey> city = CityZoneManager.zoneAt(
                level,
                position.getX() >> 4,
                position.getZ() >> 4
        );
        if (city.isEmpty()) {
            return Optional.empty();
        }
        LocalHordeSavedData.StatusSnapshot snapshot = LocalHordeSavedData
                .get(level.getServer())
                .status(city.get(), level.getGameTime());
        LocalHorde active = snapshot.activeHorde().orElse(null);
        return Optional.of(new Status(
                city.get(),
                snapshot.pressure(),
                LocalHordeConfig.PRESSURE_THRESHOLD.get(),
                snapshot.cooldownTicks(),
                active == null ? "NONE" : active.phase().name(),
                active == null ? 0 : active.strength(),
                active == null ? 0 : active.confidenceTicks()
        ));
    }

    private static void tickHorde(
            ServerLevel level,
            LocalHordeSavedData data,
            LocalHorde horde,
            int elapsedTicks
    ) {
        List<Zombie> members = loadedMembers(level, horde.id());
        if (!members.isEmpty()) {
            horde.updateAnchor(averagePosition(members));
        }

        ServerPlayer target = level.getServer().getPlayerList().getPlayer(
                horde.targetPlayer()
        );
        if (target != null && target.serverLevel() != level) {
            target = null;
        }

        if (horde.phase() == LocalHordePhase.TRACKING_PLAYER) {
            tickTracking(level, horde, members, target, elapsedTicks);
            if (horde.phase() == LocalHordePhase.TRACKING_PLAYER
                    && members.isEmpty()
                    && target != null
                    && canRematerialize(level, horde)) {
                materialize(level, horde, target, members);
                members = loadedMembers(level, horde.id());
                if (!members.isEmpty()) {
                    horde.updateAnchor(averagePosition(members));
                }
            }
            if (horde.phase() == LocalHordePhase.TRACKING_PLAYER
                    && target != null
                    && trySettlementHandoff(
                    level,
                    data,
                    horde,
                    members,
                    target
            )) {
                return;
            }
        } else if (level.getGameTime() >= horde.searchEndsAt()) {
            disperse(level, data, horde, members, level.getGameTime());
            return;
        }
        data.touch();
    }

    private static void tickTracking(
            ServerLevel level,
            LocalHorde horde,
            List<Zombie> members,
            ServerPlayer target,
            int elapsedTicks
    ) {
        boolean visible = target != null && members.stream().anyMatch(
                zombie -> zombie.distanceToSqr(target) <= 16_384.0D
                        && zombie.getSensing().hasLineOfSight(target)
        );
        if (visible) {
            horde.see(
                    target.blockPosition(),
                    LocalHordeConfig.TRACKING_CONFIDENCE_TICKS.get()
            );
        } else {
            horde.elapseConfidence(elapsedTicks);
        }
        if (horde.confidenceTicks() <= 0) {
            long searchEndsAt = level.getGameTime()
                    + LocalHordeConfig.SEARCH_DURATION_TICKS.get();
            horde.beginSearch(searchEndsAt);
            notifyTarget(
                    level,
                    horde,
                    "message.rotwire.horde.searching"
            );
            for (Zombie zombie : members) {
                zombie.setTarget(null);
                CoordinatedHostileAi.investigate(
                        zombie,
                        horde.lastKnownPosition().getCenter(),
                        searchEndsAt
                );
            }
            return;
        }
        if (target != null) {
            for (Zombie zombie : members) {
                zombie.setTarget(target);
            }
        }
    }

    private static boolean trySettlementHandoff(
            ServerLevel level,
            LocalHordeSavedData data,
            LocalHorde horde,
            List<Zombie> members,
            ServerPlayer target
    ) {
        List<SettlementThreatTarget> camps = SettlementManager.threatTargets(
                level.getServer()
        ).stream().filter(camp -> camp.cityZone().dimension().equals(
                level.dimension().location()
        )).toList();

        SettlementThreatTarget selected = null;
        if (horde.targetSettlement() != null) {
            selected = camps.stream()
                    .filter(camp -> camp.cityZone().equals(
                            horde.targetSettlement()
                    ))
                    .findFirst()
                    .orElse(null);
            if (selected == null) {
                horde.clearTargetSettlement();
            }
        }
        if (selected == null) {
            double capture = LocalHordeConfig.CAMP_CAPTURE_RADIUS.get();
            double captureSqr = capture * capture;
            selected = camps.stream()
                    .filter(camp -> target.distanceToSqr(
                            camp.campCenter().getCenter()
                    ) <= captureSqr)
                    .min(Comparator.comparingDouble(camp ->
                            target.distanceToSqr(camp.campCenter().getCenter())
                    ))
                    .orElse(null);
            if (selected != null) {
                horde.targetSettlement(selected.cityZone());
            }
        }
        if (selected == null) {
            return false;
        }

        double distanceSqr = horde.anchorPosition().distSqr(
                selected.campCenter()
        );
        double advisory = LocalHordeConfig.CAMP_ADVISORY_RADIUS.get();
        if (!horde.advisorySent() && distanceSqr <= advisory * advisory) {
            if (SettlementManager.announceIncomingHorde(
                    level,
                    selected.cityZone()
            )) {
                horde.markAdvisorySent();
            }
        }
        double warning = LocalHordeConfig.CAMP_WARNING_RADIUS.get();
        if (distanceSqr > warning * warning
                || !SettlementManager.beginIncomingSiege(
                level,
                selected.cityZone(),
                members
        )) {
            return false;
        }
        for (Zombie zombie : members) {
            clearHordeIdentity(zombie);
        }
        data.resolve(horde, level.getGameTime());
        return true;
    }

    private static void disperse(
            ServerLevel level,
            LocalHordeSavedData data,
            LocalHorde horde,
            Collection<Zombie> members,
            long now
    ) {
        for (Zombie zombie : members) {
            zombie.setTarget(null);
            clearHordeIdentity(zombie);
        }
        notifyTarget(level, horde, "message.rotwire.horde.evaded");
        data.resolve(horde, now);
    }

    private static boolean canRematerialize(
            ServerLevel level,
            LocalHorde horde
    ) {
        long last = horde.lastMaterializedAt();
        return last == Long.MIN_VALUE
                || level.getGameTime() - last
                >= LocalHordeConfig.REMATERIALIZE_DELAY_TICKS.get();
    }

    private static void materialize(
            ServerLevel level,
            LocalHorde horde,
            ServerPlayer target,
            Collection<Zombie> alreadyLoaded
    ) {
        if (level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getGameRules().getBoolean(
                GameRules.RULE_DOMOBSPAWNING
        )) {
            return;
        }
        int epoch = horde.materializationEpoch();
        if (alreadyLoaded.isEmpty()) {
            epoch = horde.beginMaterialization(level.getGameTime());
        } else {
            horde.noteMaterialization(level.getGameTime());
        }
        int attempts = Math.max(0, horde.strength() - alreadyLoaded.size());
        for (int member = 0; member < attempts; member++) {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            if (zombie == null) {
                continue;
            }
            BlockPos position = findSpawnPosition(
                    level,
                    horde.lastKnownPosition(),
                    zombie
            );
            if (position == null) {
                zombie.discard();
                continue;
            }
            EventHooks.finalizeMobSpawn(
                    zombie,
                    level,
                    level.getCurrentDifficultyAt(position),
                    MobSpawnType.EVENT,
                    null
            );
            zombie.getPersistentData().putUUID(HORDE_ID_TAG, horde.id());
            zombie.getPersistentData().putInt(
                    MATERIALIZATION_EPOCH_TAG,
                    epoch
            );
            zombie.setTarget(target);
            level.tryAddFreshEntityWithPassengers(zombie);
        }
    }

    private static BlockPos findSpawnPosition(
            ServerLevel level,
            BlockPos origin,
            Zombie zombie
    ) {
        int minimum = LocalHordeConfig.minimumSpawnDistance();
        int maximum = LocalHordeConfig.maximumSpawnDistance();
        RandomSource random = level.getRandom();
        for (int attempt = 0;
             attempt < LocalHordeConfig.SPAWN_POSITION_ATTEMPTS.get();
             attempt++) {
            double angle = random.nextDouble() * Math.TAU;
            double distance = minimum
                    + random.nextDouble() * Math.max(0, maximum - minimum);
            int x = (int) Math.floor(origin.getX()
                    + Math.cos(angle) * distance);
            int z = (int) Math.floor(origin.getZ()
                    + Math.sin(angle) * distance);
            if (!level.hasChunk(x >> 4, z >> 4)) {
                continue;
            }
            BlockPos candidate = new BlockPos(
                    x,
                    level.getHeight(
                            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                            x,
                            z
                    ),
                    z
            );
            if (!level.isAreaLoaded(candidate, 1)
                    || !level.isPositionEntityTicking(candidate)
                    || !level.getWorldBorder().isWithinBounds(candidate)
                    || !level.canSeeSky(candidate)
                    || !level.getFluidState(candidate).isEmpty()
                    || !level.getBlockState(candidate.below()).isFaceSturdy(
                    level,
                    candidate.below(),
                    net.minecraft.core.Direction.UP
            )) {
                continue;
            }
            zombie.moveTo(
                    candidate.getX() + 0.5D,
                    candidate.getY(),
                    candidate.getZ() + 0.5D,
                    random.nextFloat() * 360.0F,
                    0.0F
            );
            if (level.noCollision(zombie)
                    && zombie.checkSpawnObstruction(level)) {
                return candidate;
            }
        }
        return null;
    }

    private static List<Zombie> loadedMembers(
            ServerLevel level,
            UUID hordeId
    ) {
        List<Zombie> members = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Zombie zombie
                    && zombie.isAlive()
                    && zombie.getPersistentData().hasUUID(HORDE_ID_TAG)
                    && hordeId.equals(zombie.getPersistentData().getUUID(
                    HORDE_ID_TAG
            ))) {
                members.add(zombie);
            }
        }
        return members;
    }

    private static BlockPos averagePosition(Collection<Zombie> zombies) {
        double x = 0.0D;
        double y = 0.0D;
        double z = 0.0D;
        for (Zombie zombie : zombies) {
            x += zombie.getX();
            y += zombie.getY();
            z += zombie.getZ();
        }
        int count = Math.max(1, zombies.size());
        return BlockPos.containing(x / count, y / count, z / count);
    }

    private static void clearHordeIdentity(Zombie zombie) {
        zombie.getPersistentData().remove(HORDE_ID_TAG);
        zombie.getPersistentData().remove(MATERIALIZATION_EPOCH_TAG);
    }

    private static void notifyTarget(
            ServerLevel level,
            LocalHorde horde,
            String translationKey
    ) {
        ServerPlayer target = level.getServer().getPlayerList().getPlayer(
                horde.targetPlayer()
        );
        if (target != null && target.serverLevel() == level) {
            notify(target, translationKey);
        }
    }

    private static void notify(
            ServerPlayer player,
            String translationKey
    ) {
        Component message = Component.translatable(translationKey);
        player.sendSystemMessage(message);
        player.displayClientMessage(message, true);
    }

    private static ServerLevel levelFor(
            MinecraftServer server,
            CityZoneKey city
    ) {
        ResourceKey<Level> key = ResourceKey.create(
                Registries.DIMENSION,
                city.dimension()
        );
        return server.getLevel(key);
    }

    public record Status(
            CityZoneKey city,
            double pressure,
            double threshold,
            long cooldownTicks,
            String phase,
            int strength,
            int confidenceTicks
    ) {
    }

    private LocalHordeManager() {
    }
}
