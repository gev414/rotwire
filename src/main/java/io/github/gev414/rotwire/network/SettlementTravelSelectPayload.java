package io.github.gev414.rotwire.network;

import io.github.gev414.rotwire.Rotwire;
import io.github.gev414.rotwire.settlement.SettlementTravelManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record SettlementTravelSelectPayload(
        BlockPos sourceRadio,
        UUID destinationId
) implements CustomPacketPayload {

    public static final Type<SettlementTravelSelectPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(
                    Rotwire.MOD_ID,
                    "settlement_travel_select"
            )
    );
    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            SettlementTravelSelectPayload
            > STREAM_CODEC = new StreamCodec<>() {
                @Override
                public SettlementTravelSelectPayload decode(
                        RegistryFriendlyByteBuf buffer
                ) {
                    return new SettlementTravelSelectPayload(
                            buffer.readBlockPos(), buffer.readUUID()
                    );
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        SettlementTravelSelectPayload payload
                ) {
                    buffer.writeBlockPos(payload.sourceRadio);
                    buffer.writeUUID(payload.destinationId);
                }
            };

    public static void handle(
            SettlementTravelSelectPayload payload,
            IPayloadContext context
    ) {
        if (context.player() instanceof ServerPlayer player) {
            SettlementTravelManager.beginTravel(
                    player,
                    payload.sourceRadio,
                    payload.destinationId
            );
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
