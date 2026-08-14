package io.github.gev414.rotwire.horde;

import io.github.gev414.rotwire.city.CityZoneKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalHordePersistenceTest {

    @Test
    void pursuitControllerKeepsSearchAndSettlementStateAcrossRestart() {
        CityZoneKey source = new CityZoneKey(
                ResourceLocation.parse("minecraft:overworld"),
                -4,
                7,
                false
        );
        CityZoneKey settlement = new CityZoneKey(
                ResourceLocation.parse("minecraft:overworld"),
                10,
                12,
                false
        );
        UUID id = UUID.randomUUID();
        UUID player = UUID.randomUUID();
        LocalHorde horde = new LocalHorde(
                id,
                source,
                player,
                new BlockPos(20, 70, 30),
                14,
                1_200
        );

        horde.updateAnchor(new BlockPos(25, 68, 36));
        horde.beginMaterialization(500L);
        horde.targetSettlement(settlement);
        horde.markAdvisorySent();
        horde.beginSearch(2_000L);

        LocalHorde restored = LocalHorde.load(horde.save());
        assertEquals(id, restored.id());
        assertEquals(source, restored.sourceCity());
        assertEquals(player, restored.targetPlayer());
        assertEquals(new BlockPos(20, 70, 30),
                restored.lastKnownPosition());
        assertEquals(new BlockPos(25, 68, 36), restored.anchorPosition());
        assertEquals(14, restored.strength());
        assertEquals(LocalHordePhase.SEARCHING, restored.phase());
        assertEquals(2_000L, restored.searchEndsAt());
        assertEquals(1, restored.materializationEpoch());
        assertEquals(500L, restored.lastMaterializedAt());
        assertEquals(settlement, restored.targetSettlement());
        assertTrue(restored.advisorySent());
    }
}
