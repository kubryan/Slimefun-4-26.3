package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.BlockKey;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.DisplaySlotEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FurnitureRepositorySerializationTest {

    @Test
    void displayItemsEncodeAndDecodeRoundTrip() {
        Map<Integer, DisplaySlotEntry> original = new LinkedHashMap<>();
        original.put(0, new DisplaySlotEntry("rO0ABXNyABFqYXZhLmxhbmcuU3RyaW5n", true));
        original.put(2, new DisplaySlotEntry("QUJDREVGR0hJSktMTU5PUA==", false));

        String encoded = FurnitureRepository.encodeDisplayItems(original);
        assertEquals("0:1:rO0ABXNyABFqYXZhLmxhbmcuU3RyaW5n;2:0:QUJDREVGR0hJSktMTU5PUA==", encoded);

        Map<Integer, DisplaySlotEntry> decoded = FurnitureRepository.decodeDisplayItems(encoded);
        assertEquals(2, decoded.size());
        assertEquals(original.get(0), decoded.get(0));
        assertEquals(original.get(2), decoded.get(2));
        assertTrue(FurnitureRepository.decodeDisplayItems("").isEmpty());
    }

    @Test
    void yamlFallbackSaveAndLoadRoundTrip(@TempDir Path tempDir) {
        File yamlFile = tempDir.resolve("furniture-data.yml").toFile();
        FurnitureRepository repo = new FurnitureRepository(null, yamlFile);

        UUID id = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        Map<Integer, DisplaySlotEntry> items = Map.of(0, new DisplaySlotEntry("VEVTVA==", true));
        FurnitureInstance inst = new FurnitureInstance(
                id,
                new BlockKey("world", 12, 70, -45),
                "gramophone",
                owner,
                135f,
                0.125f, -0.0625f, 0.25f,
                FurnitureWoodType.CHERRY,
                FurnitureDyeColor.PURPLE,
                true,
                "cat_disc",
                20,
                items,
                123456789L
        );

        repo.saveAllToYamlAtomic(List.of(inst));
        assertTrue(yamlFile.isFile());

        List<FurnitureInstance> loaded = repo.loadAllFromYaml();
        assertEquals(1, loaded.size());
        FurnitureInstance back = loaded.get(0);
        assertEquals(id, back.instanceId());
        assertEquals(new BlockKey("world", 12, 70, -45), back.anchor());
        assertEquals("gramophone", back.definitionId());
        assertEquals(owner, back.ownerUuid());
        assertEquals(135f, back.yawDegrees(), 1e-4f);
        assertEquals(0.125f, back.offsetX(), 1e-4f);
        assertEquals(-0.0625f, back.offsetY(), 1e-4f);
        assertEquals(0.25f, back.offsetZ(), 1e-4f);
        assertEquals(FurnitureWoodType.CHERRY, back.woodType());
        assertEquals(FurnitureDyeColor.PURPLE, back.dyeColor());
        assertTrue(back.active());
        assertEquals("cat_disc", back.musicTrackId());
        assertEquals(20, back.musicRadius());
        assertEquals(new DisplaySlotEntry("VEVTVA==", true), back.getDisplayItem(0));
    }
}
