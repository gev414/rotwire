package io.github.gev414.rotwire.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModPayloads {

    private static final String PROTOCOL_VERSION = "7";

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION);
        registrar.playToClient(
                HordeAtmospherePayload.TYPE,
                HordeAtmospherePayload.STREAM_CODEC,
                HordeAtmospherePayload::handle
        );
        registrar.playToClient(
                CityStatusPayload.TYPE,
                CityStatusPayload.STREAM_CODEC,
                CityStatusPayload::handle
        );
        registrar.playToClient(
                SurvivalStatusPayload.TYPE,
                SurvivalStatusPayload.STREAM_CODEC,
                SurvivalStatusPayload::handle
        );
        registrar.playToClient(
                WeatherForecastPayload.TYPE,
                WeatherForecastPayload.STREAM_CODEC,
                WeatherForecastPayload::handle
        );
        registrar.playToClient(
                WeatherExposurePayload.TYPE,
                WeatherExposurePayload.STREAM_CODEC,
                WeatherExposurePayload::handle
        );
        registrar.playToClient(
                CourierChoiceOpenPayload.TYPE,
                CourierChoiceOpenPayload.STREAM_CODEC,
                CourierChoiceOpenPayload::handle
        );
        registrar.playToClient(
                SettlementTravelOpenPayload.TYPE,
                SettlementTravelOpenPayload.STREAM_CODEC,
                SettlementTravelOpenPayload::handle
        );
        registrar.playToServer(
                CourierChoiceSelectPayload.TYPE,
                CourierChoiceSelectPayload.STREAM_CODEC,
                CourierChoiceSelectPayload::handle
        );
        registrar.playToServer(
                SettlementNamePayload.TYPE,
                SettlementNamePayload.STREAM_CODEC,
                SettlementNamePayload::handle
        );
        registrar.playToServer(
                SettlementTravelSelectPayload.TYPE,
                SettlementTravelSelectPayload.STREAM_CODEC,
                SettlementTravelSelectPayload::handle
        );
    }

    private ModPayloads() {
    }
}
