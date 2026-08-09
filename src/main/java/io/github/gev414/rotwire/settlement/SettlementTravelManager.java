package io.github.gev414.rotwire.settlement;

import io.github.gev414.rotwire.block.entity.RadioTransmitterBlockEntity;
import io.github.gev414.rotwire.city.CityZoneKey;
import io.github.gev414.rotwire.config.SettlementConfig;
import io.github.gev414.rotwire.network.SettlementTravelOpenPayload;
import io.github.gev414.rotwire.sleep.CampInspector;
import io.github.gev414.rotwire.sleep.CampStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative travel between fixed primary settlement radios.
 */
public final class SettlementTravelManager {

    private static final double RADIO_USE_DISTANCE_SQUARED = 64.0D;
    private static final Map<UUID, PendingTravel> PENDING = new HashMap<>();

    public static boolean openDestinations(
            ServerPlayer player,
            RadioTransmitterBlockEntity radio
    ) {
        SourceContext source = sourceContext(player, radio.getBlockPos(), true);
        if (source == null) {
            return false;
        }
        List<SettlementTravelOpenPayload.Destination> destinations =
                new ArrayList<>();
        for (SettlementTravelDestination destination
                : SettlementManager.travelDestinations(player.getServer())) {
            if (destination.settlementId().equals(source.settlement().id())
                    || !destination.cityZone().dimension().equals(
                    source.settlement().cityZone().dimension()
            )) {
                continue;
            }
            int distance = horizontalDistance(
                    source.settlement().primaryRadioPosition(),
                    destination.primaryRadioPosition()
            );
            destinations.add(new SettlementTravelOpenPayload.Destination(
                    destination.settlementId(),
                    destination.name(),
                    distance,
                    rationCost(distance),
                    destination.population(),
                    destination.rations()
            ));
        }
        destinations.sort(Comparator
                .comparingInt(SettlementTravelOpenPayload.Destination::distance)
                .thenComparing(
                        SettlementTravelOpenPayload.Destination::name,
                        String.CASE_INSENSITIVE_ORDER
                ));
        PacketDistributor.sendToPlayer(
                player,
                new SettlementTravelOpenPayload(
                        radio.getBlockPos(),
                        source.settlement().name(),
                        destinations
                )
        );
        return true;
    }

    public static void beginTravel(
            ServerPlayer player,
            BlockPos sourceRadio,
            UUID destinationId
    ) {
        SourceContext source = sourceContext(player, sourceRadio, true);
        if (source == null) {
            return;
        }
        SettlementTravelDestination destination = SettlementManager
                .travelDestination(player.getServer(), destinationId)
                .filter(value -> !value.settlementId().equals(
                        source.settlement().id()
                ))
                .filter(value -> value.cityZone().dimension().equals(
                        source.settlement().cityZone().dimension()
                ))
                .orElse(null);
        if (destination == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.destination_unavailable"
            ));
            return;
        }
        int distance = horizontalDistance(
                source.settlement().primaryRadioPosition(),
                destination.primaryRadioPosition()
        );
        int cost = rationCost(distance);
        SettlementManager.refreshStockpile(
                player.serverLevel(),
                source.settlement().cityZone(),
                true
        );
        SettlementSnapshot refreshed = SettlementManager.status(
                player.serverLevel(),
                source.settlement().cityZone()
        ).orElse(source.settlement());
        if (refreshed.rations() < cost) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.insufficient_rations",
                    cost,
                    refreshed.rations()
            ));
            return;
        }

        player.closeContainer();
        int delay = SettlementConfig.FAST_TRAVEL_DEPARTURE_DELAY_TICKS.get();
        if (delay <= 0) {
            complete(player, sourceRadio, destinationId);
            return;
        }
        PENDING.put(player.getUUID(), new PendingTravel(
                sourceRadio.immutable(),
                player.serverLevel().dimension().location(),
                destinationId,
                player.serverLevel().getGameTime() + delay
        ));
        showCountdown(player, delay);
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, PendingTravel>> iterator =
                PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, PendingTravel> entry = iterator.next();
            ServerPlayer player = event.getServer().getPlayerList()
                    .getPlayer(entry.getKey());
            if (player == null) {
                iterator.remove();
                continue;
            }
            PendingTravel pending = entry.getValue();
            if (!isStillAtSource(player, pending)) {
                iterator.remove();
                player.displayClientMessage(Component.translatable(
                        "message.rotwire.travel.cancelled"
                ), true);
                continue;
            }
            long remaining = pending.departAt()
                    - player.serverLevel().getGameTime();
            if (remaining <= 0L) {
                iterator.remove();
                complete(
                        player,
                        pending.sourceRadio(),
                        pending.destinationId()
                );
            } else if (remaining % 20L == 0L) {
                if (sourceContext(
                        player, pending.sourceRadio(), false
                ) == null) {
                    iterator.remove();
                    player.displayClientMessage(Component.translatable(
                            "message.rotwire.travel.cancelled"
                    ), true);
                    continue;
                }
                showCountdown(player, remaining);
            }
        }
    }

    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && PENDING.remove(player.getUUID()) != null) {
            player.displayClientMessage(Component.translatable(
                    "message.rotwire.travel.cancelled_damage"
            ), true);
        }
    }

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        PENDING.remove(event.getEntity().getUUID());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING.clear();
    }

    private static void complete(
            ServerPlayer player,
            BlockPos sourceRadio,
            UUID destinationId
    ) {
        SourceContext source = sourceContext(player, sourceRadio, true);
        if (source == null) {
            return;
        }
        SettlementTravelDestination destination = SettlementManager
                .travelDestination(player.getServer(), destinationId)
                .filter(value -> value.cityZone().dimension().equals(
                        source.settlement().cityZone().dimension()
                ))
                .orElse(null);
        if (destination == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.destination_unavailable"
            ));
            return;
        }
        ServerLevel destinationLevel = levelFor(
                player.getServer(), destination.cityZone()
        );
        if (destinationLevel == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.destination_unavailable"
            ));
            return;
        }

        destinationLevel.getChunkAt(destination.primaryRadioPosition());
        if (!(destinationLevel.getBlockEntity(
                destination.primaryRadioPosition()
        ) instanceof RadioTransmitterBlockEntity destinationRadio)) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.destination_unavailable"
            ));
            return;
        }
        destinationRadio.refreshSettlement(destinationLevel);
        CampStatus destinationCamp = CampInspector.inspectRadio(
                destinationLevel,
                destination.primaryRadioPosition()
        );
        SettlementSnapshot destinationSettlement = destinationRadio
                .settlement(destinationLevel).orElse(null);
        if (!destinationCamp.active()
                || !destinationRadio.isConnected(destinationLevel.getGameTime())
                || destinationSettlement == null
                || !destinationSettlement.id().equals(destinationId)
                || !SettlementManager.canFastTravel(destinationSettlement)) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.destination_unavailable"
            ));
            return;
        }

        BlockPos arrival = findSafeArrival(
                destinationLevel,
                player,
                destinationCamp.center(),
                Math.min(
                        destinationCamp.radius(),
                        SettlementConfig.FAST_TRAVEL_ARRIVAL_SEARCH_RADIUS.get()
                )
        );
        if (arrival == null) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.no_safe_arrival"
            ));
            return;
        }

        int distance = horizontalDistance(
                source.settlement().primaryRadioPosition(),
                destination.primaryRadioPosition()
        );
        int cost = rationCost(distance);
        if (!SettlementManager.withdrawRations(
                player.serverLevel(),
                source.settlement().cityZone(),
                cost
        )) {
            player.sendSystemMessage(Component.translatable(
                    "message.rotwire.travel.insufficient_rations",
                    cost,
                    SettlementManager.status(
                            player.serverLevel(),
                            source.settlement().cityZone()
                    ).map(SettlementSnapshot::rations).orElse(0)
            ));
            return;
        }

        player.teleportTo(
                destinationLevel,
                arrival.getX() + 0.5D,
                arrival.getY(),
                arrival.getZ() + 0.5D,
                player.getYRot(),
                player.getXRot()
        );
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0.0F;
        player.sendSystemMessage(Component.translatable(
                "message.rotwire.travel.arrived",
                destination.name(),
                cost
        ));
    }

    @Nullable
    private static SourceContext sourceContext(
            ServerPlayer player,
            BlockPos sourceRadio,
            boolean explainFailure
    ) {
        if (!SettlementConfig.FAST_TRAVEL_ENABLED.get()
                || !player.isAlive()
                || player.isSpectator()
                || player.distanceToSqr(
                        sourceRadio.getX() + 0.5D,
                        sourceRadio.getY() + 0.5D,
                        sourceRadio.getZ() + 0.5D
                ) > RADIO_USE_DISTANCE_SQUARED
                || !(player.serverLevel().getBlockEntity(sourceRadio)
                instanceof RadioTransmitterBlockEntity radio)) {
            if (explainFailure) {
                player.sendSystemMessage(Component.translatable(
                        "message.rotwire.travel.source_unavailable"
                ));
            }
            return null;
        }
        radio.refreshSettlement(player.serverLevel());
        CampStatus camp = CampInspector.inspectRadio(
                player.serverLevel(), player, sourceRadio
        );
        SettlementSnapshot settlement = radio.settlement(
                player.serverLevel()
        ).orElse(null);
        if (!camp.active()
                || !radio.isConnected(player.serverLevel().getGameTime())
                || settlement == null
                || !SettlementManager.canFastTravel(settlement)
                || SettlementManager.travelDestination(
                        player.getServer(), settlement.id()
                ).isEmpty()) {
            if (explainFailure) {
                player.sendSystemMessage(Component.translatable(
                        "message.rotwire.travel.requires_operational",
                        SettlementConfig.FAST_TRAVEL_MINIMUM_POPULATION.get()
                ));
            }
            return null;
        }
        return new SourceContext(settlement);
    }

    private static boolean isStillAtSource(
            ServerPlayer player,
            PendingTravel pending
    ) {
        BlockPos source = pending.sourceRadio();
        return SettlementConfig.FAST_TRAVEL_ENABLED.get()
                && player.isAlive()
                && !player.isSpectator()
                && player.serverLevel().dimension().location().equals(
                        pending.sourceDimension()
                )
                && player.distanceToSqr(
                        source.getX() + 0.5D,
                        source.getY() + 0.5D,
                        source.getZ() + 0.5D
                ) <= RADIO_USE_DISTANCE_SQUARED
                && player.serverLevel().getBlockEntity(source)
                instanceof RadioTransmitterBlockEntity;
    }

    @Nullable
    private static BlockPos findSafeArrival(
            ServerLevel level,
            ServerPlayer player,
            BlockPos center,
            int radius
    ) {
        int safeRadius = Math.max(1, radius);
        for (int ring = 0; ring <= safeRadius; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z++) {
                    if (ring > 0 && Math.max(Math.abs(x), Math.abs(z)) != ring) {
                        continue;
                    }
                    for (int yOffset : new int[]{0, 1, -1, 2, -2, 3, -3}) {
                        BlockPos candidate = center.offset(x, yOffset, z);
                        if (isSafeArrival(level, player, candidate)) {
                            return candidate.immutable();
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean isSafeArrival(
            ServerLevel level,
            ServerPlayer player,
            BlockPos feet
    ) {
        if (feet.getY() <= level.getMinBuildHeight()
                || feet.getY() + 2 >= level.getMaxBuildHeight()
                || !level.getFluidState(feet).isEmpty()
                || !level.getFluidState(feet.above()).isEmpty()
                || !level.getBlockState(feet.below()).isFaceSturdy(
                        level, feet.below(), Direction.UP
                )) {
            return false;
        }
        AABB bounds = player.getDimensions(Pose.STANDING).makeBoundingBox(
                feet.getX() + 0.5D,
                feet.getY(),
                feet.getZ() + 0.5D
        );
        return level.noCollision(player, bounds);
    }

    private static int horizontalDistance(BlockPos first, BlockPos second) {
        long dx = (long) first.getX() - second.getX();
        long dz = (long) first.getZ() - second.getZ();
        return (int) Math.min(
                Integer.MAX_VALUE,
                Math.round(Math.sqrt((double) dx * dx + (double) dz * dz))
        );
    }

    private static int rationCost(int distance) {
        return SettlementTravelRules.rationCost(
                distance,
                SettlementConfig.FAST_TRAVEL_BASE_RATION_COST.get(),
                SettlementConfig.FAST_TRAVEL_DISTANCE_PER_COST_STEP.get(),
                SettlementConfig.FAST_TRAVEL_RATIONS_PER_COST_STEP.get()
        );
    }

    private static void showCountdown(ServerPlayer player, long ticks) {
        long seconds = Math.max(1L, (ticks + 19L) / 20L);
        player.displayClientMessage(Component.translatable(
                "message.rotwire.travel.departing",
                seconds
        ), true);
    }

    @Nullable
    private static ServerLevel levelFor(
            MinecraftServer server,
            CityZoneKey cityZone
    ) {
        ResourceKey<Level> key = ResourceKey.create(
                Registries.DIMENSION,
                cityZone.dimension()
        );
        return server.getLevel(key);
    }

    private record SourceContext(SettlementSnapshot settlement) {
    }

    private record PendingTravel(
            BlockPos sourceRadio,
            ResourceLocation sourceDimension,
            UUID destinationId,
            long departAt
    ) {
    }

    private SettlementTravelManager() {
    }
}
