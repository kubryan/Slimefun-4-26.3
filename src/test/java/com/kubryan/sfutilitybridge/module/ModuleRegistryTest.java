package com.kubryan.sfutilitybridge.module;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ModuleRegistryTest {

    @Test
    void registersAndReloadsSingleModuleIndependently() {
        ModuleRegistry registry = new ModuleRegistry();
        AtomicInteger landReloads = new AtomicInteger();
        AtomicInteger farmReloads = new AtomicInteger();

        registry.registerSimple("land", "領地系統", landReloads::incrementAndGet);
        registry.registerSimple("farm", "農牧系統", farmReloads::incrementAndGet);

        assertEquals(2, registry.size());
        assertTrue(registry.reloadModule("LAND"));
        assertEquals(1, landReloads.get());
        assertEquals(0, farmReloads.get());
        assertFalse(registry.reloadModule("nonexistent"));
    }
}
