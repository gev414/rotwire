package io.github.gev414.rotwire.client;

import io.github.gev414.rotwire.network.SettlementTravelOpenPayload;
import io.github.gev414.rotwire.network.SettlementTravelSelectPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

final class SettlementTravelScreen extends Screen {

    private static final int PANEL_WIDTH = 300;
    private static final int PANEL_HEIGHT = 250;
    private static final int ROWS_PER_PAGE = 5;
    private final SettlementTravelOpenPayload payload;
    private final List<SettlementTravelOpenPayload.Destination> destinations;
    private int page;

    SettlementTravelScreen(SettlementTravelOpenPayload payload) {
        super(Component.translatable("screen.rotwire.travel.title"));
        this.payload = payload;
        this.destinations = payload.destinations();
    }

    @Override
    protected void init() {
        populateWidgets();
    }

    private void populateWidgets() {
        clearWidgets();
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        int first = page * ROWS_PER_PAGE;
        int last = Math.min(destinations.size(), first + ROWS_PER_PAGE);
        for (int index = first; index < last; index++) {
            SettlementTravelOpenPayload.Destination destination =
                    destinations.get(index);
            addRenderableWidget(Button.builder(
                    Component.translatable(
                            "screen.rotwire.travel.destination",
                            destination.name(),
                            destination.distance(),
                            destination.rationCost()
                    ),
                    button -> choose(destination)
            ).bounds(
                    left + 18,
                    top + 55 + (index - first) * 31,
                    PANEL_WIDTH - 36,
                    24
            ).build());
        }

        int pages = Math.max(1, (destinations.size() + ROWS_PER_PAGE - 1)
                / ROWS_PER_PAGE);
        Button previous = addRenderableWidget(Button.builder(
                Component.literal("<"),
                button -> {
                    page--;
                    populateWidgets();
                }
        ).bounds(left + 18, top + PANEL_HEIGHT - 31, 28, 20).build());
        previous.active = page > 0;
        Button next = addRenderableWidget(Button.builder(
                Component.literal(">"),
                button -> {
                    page++;
                    populateWidgets();
                }
        ).bounds(
                left + PANEL_WIDTH - 46,
                top + PANEL_HEIGHT - 31,
                28,
                20
        ).build());
        next.active = page + 1 < pages;
    }

    @Override
    public void render(
            GuiGraphics graphics,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        int left = (width - PANEL_WIDTH) / 2;
        int top = (height - PANEL_HEIGHT) / 2;
        graphics.fill(0, 0, width, height, 0xB0000000);
        graphics.fill(
                left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xF0141A17
        );
        graphics.fill(
                left + 1, top + 1, left + PANEL_WIDTH - 1, top + 2, 0xFF536B4E
        );
        graphics.drawCenteredString(
                font, title, width / 2, top + 12, 0xFFD8E7D4
        );
        graphics.drawCenteredString(
                font,
                Component.translatable(
                        "screen.rotwire.travel.source", payload.sourceName()
                ),
                width / 2,
                top + 29,
                0xFF8DA18B
        );
        if (destinations.isEmpty()) {
            graphics.drawCenteredString(
                    font,
                    Component.translatable("screen.rotwire.travel.none"),
                    width / 2,
                    top + 91,
                    0xFFD17863
            );
        }
        int pages = Math.max(1, (destinations.size() + ROWS_PER_PAGE - 1)
                / ROWS_PER_PAGE);
        graphics.drawCenteredString(
                font,
                Component.translatable(
                        "screen.rotwire.travel.page", page + 1, pages
                ),
                width / 2,
                top + PANEL_HEIGHT - 25,
                0xFF8DA18B
        );
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void choose(SettlementTravelOpenPayload.Destination destination) {
        PacketDistributor.sendToServer(new SettlementTravelSelectPayload(
                payload.sourceRadio(), destination.settlementId()
        ));
        onClose();
    }
}
