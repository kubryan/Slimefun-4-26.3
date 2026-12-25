package com.kubryan.sfutilitybridge.chunkloader;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證共用引用計數 {@link PluginChunkTicketRegistry} 杜絕區塊加載器與區塊破壞器互踢票據。
 */
class PluginChunkTicketRegistryTest {

    @Test
    void sharedChunkDoesNotRemoveTicketUntilLastHolderReleases() {
        List<String> events = new ArrayList<>();
        PluginChunkTicketRegistry registry = new PluginChunkTicketRegistry(new PluginChunkTicketRegistry.TicketBackend() {
            @Override
            public void addTicket(String worldName, int chunkX, int chunkZ) {
                events.add("ADD:" + worldName + ":" + chunkX + "," + chunkZ);
            }

            @Override
            public void removeTicket(String worldName, int chunkX, int chunkZ) {
                events.add("REM:" + worldName + ":" + chunkX + "," + chunkZ);
            }
        });

        // 區塊加載器與區塊破壞器同時持有 (3, -2)
        assertTrue(registry.acquire("world", 3, -2, "chunkloader:pool"));
        assertTrue(registry.acquire("world", 3, -2, "chunkdestroyer:world:50:64:-20"));
        assertEquals(2, registry.getHolderCount("world", 3, -2));
        assertEquals(List.of("ADD:world:3,-2"), events);

        // 重複申請同一持有者不重複計數
        assertFalse(registry.acquire("world", 3, -2, "chunkloader:pool"));
        assertEquals(2, registry.getHolderCount("world", 3, -2));

        // 區塊破壞器停機歸還票據 → 區塊加載器仍在運作，絕不撤銷底層票據！
        assertTrue(registry.release("world", 3, -2, "chunkdestroyer:world:50:64:-20"));
        assertEquals(1, registry.getHolderCount("world", 3, -2));
        assertEquals(List.of("ADD:world:3,-2"), events);

        // 區塊加載器也歸還後才撤銷唯一一次底層票據
        assertTrue(registry.release("world", 3, -2, "chunkloader:pool"));
        assertEquals(0, registry.getHolderCount("world", 3, -2));
        assertEquals(List.of("ADD:world:3,-2", "REM:world:3,-2"), events);
    }

    @Test
    void releaseAllByPrefixPreservesOtherModuleTickets() {
        List<String> events = new ArrayList<>();
        PluginChunkTicketRegistry registry = new PluginChunkTicketRegistry(new PluginChunkTicketRegistry.TicketBackend() {
            @Override
            public void addTicket(String worldName, int chunkX, int chunkZ) {
                events.add("ADD:" + chunkX + "," + chunkZ);
            }

            @Override
            public void removeTicket(String worldName, int chunkX, int chunkZ) {
                events.add("REM:" + chunkX + "," + chunkZ);
            }
        });

        registry.acquire("world", 0, 0, "chunkloader:pool");
        registry.acquire("world", 0, 0, "chunkdestroyer:A");
        registry.acquire("world", 1, 1, "chunkloader:pool");

        registry.releaseAllByPrefix("chunkloader:");
        // (0,0) 仍有 chunkdestroyer:A 持有；(1,1) 無其他持有者被撤銷
        assertEquals(1, registry.getHolderCount("world", 0, 0));
        assertEquals(0, registry.getHolderCount("world", 1, 1));
        assertTrue(events.contains("REM:1,1"));
        assertFalse(events.contains("REM:0,0"));

        registry.releaseAll();
        assertEquals(0, registry.getHolderCount("world", 0, 0));
        assertTrue(events.contains("REM:0,0"));
    }
}
