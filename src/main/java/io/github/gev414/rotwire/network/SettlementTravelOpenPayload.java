package io.github.gev414.rotwire.network;

import io.github.gev414.rotwire.Rotwire;
import io.github.gev414.rotwire.client.SettlementTravelClient;
import io.github.gev414.rotwire.settlement.SettlementNameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record SettlementTravelOpenPayload(
        BlockPos sourceRadio,
        String sourceName,
        List<Destination> destinations
) implements CustomPacketPayload {

    private static final int MAX_DESTINATIONS = 128;
    public static final Type<SettlementTravelOpenPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(
                    Rotwire.MOD_ID,
                    "settlement_travel_open"
            )
    );
    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            SettlementTravelOpenPayload
            > STREAM_CODEC = new StreamCodec<>() {
                @Override
                public SettlementTravelOpenPayload decode(
                        RegistryFriendlyByteBuf buffer
                ) {
                    BlockPos source = buffer.readBlockPos();
                    String sourceName = buffer.readUtf(
                            SettlementNameRules.MAX_LENGTH
                    );
                    int count = Math.min(
                            MAX_DESTINATIONS,
                            Math.max(0, buffer.readVarInt())
                    );
                    List<Destination> destinations = new ArrayList<>(count);
                    for (int index = 0; index < count; index++) {
                        destinations.add(new Destination(
                                buffer.readUUID(),
                                buffer.readUtf(SettlementNameRules.MAX_LENGTH),
                                buffer.readVarInt(),
                                buffer.readVarInt(),
                                buffer.readVarInt(),
                                buffer.readVarInt()
                        ));
                    }
                    return new SettlementTravelOpenPayload(
                            source, sourceName, destinations
                    );
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        SettlementTravelOpenPayload payload
                ) {
                    buffer.writeBlockPos(payload.sourceRadio);
                    buffer.writeUtf(
                            payload.sourceName,
                            SettlementNameRules.MAX_LENGTH
                    );
                    int count = Math.min(
                            MAX_DESTINATIONS, payload.destinations.size()
                    );
                    buffer.writeVarInt(count);
                    for (int index = 0; index < count; index++) {
                        Destination destination = payload.destinations.get(index);
                        buffer.writeUUID(destination.settlementId);
                        buffer.writeUtf(
                                destination.name,
                                SettlementNameRules.MAX_LENGTH
                        );
                        buffer.writeVarInt(destination.distance);
                        buffer.writeVarInt(destination.rationCost);
                        buffer.writeVarInt(destination.population);
                        buffer.writeVarInt(destination.rations);
                    }
                }
            };

    public static void handle(
            SettlementTravelOpenPayload payload,
            IPayloadContext context
    ) {
        SettlementTravelClient.open(payload);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record Destination(
            UUID settlementId,
            String name,
            int distance,
            int rationCost,
            int population,
            int rations
    ) {
    }
}
