package com.kubryan.sfutilitybridge.storage;

import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 離線單元測試：驗證 {@link AdjacentStorageBridge} 四階段寫入優先權、防大容量桶溢出銷毀、
 * 無損抽料與餘料自動歸還機制（完全零 Bukkit Registry 靜態依賴）。
 */
class AdjacentStorageBridgeTest {

    private record TestStack(String id, int amount) {
        boolean isEmpty() {
            return id == null || id.isBlank() || amount <= 0;
        }
    }

    private static final class FakeBulkEndpoint implements AdjacentStorageBridge.GenericEndpoint<TestStack> {
        private String storedId;
        private long stored;
        private final long capacity;

        FakeBulkEndpoint(@Nullable String storedId, long stored, long capacity) {
            this.storedId = storedId;
            this.stored = stored;
            this.capacity = capacity;
        }

        @Override public StorageEndpoint.EndpointKind kind() { return StorageEndpoint.EndpointKind.BULK_BARREL; }
        @Override public int usedSlots() { return stored > 0 ? 1 : 0; }
        @Override public int totalSlots() { return 1; }
        @Override public boolean isEmptyBulk() { return stored <= 0 || storedId == null; }

        @Override
        public boolean matchesNonEmptyBulk(TestStack candidate) {
            return stored > 0 && storedId != null && storedId.equals(candidate.id()) && stored < capacity;
        }

        @Override
        public @Nullable TestStack insertIntoExisting(TestStack remaining) {
            if (!matchesNonEmptyBulk(remaining)) return remaining;
            long space = Math.max(0L, capacity - stored);
            int accept = (int) Math.min(space, remaining.amount());
            stored += accept;
            int left = remaining.amount() - accept;
            return left <= 0 ? null : new TestStack(remaining.id(), left);
        }

        @Override
        public @Nullable TestStack insertIntoEmpty(TestStack remaining) {
            if (!isEmptyBulk()) return remaining;
            storedId = remaining.id();
            int accept = (int) Math.min(capacity, remaining.amount());
            stored = accept;
            int left = remaining.amount() - accept;
            return left <= 0 ? null : new TestStack(remaining.id(), left);
        }

        @Override
        public Map<TestStack, Long> snapshotItems() {
            Map<TestStack, Long> map = new LinkedHashMap<>();
            if (stored > 0 && storedId != null) {
                map.put(new TestStack(storedId, 1), stored);
            }
            return map;
        }

        @Override
        public int extract(TestStack template, int requestedAmount, List<TestStack> extractedOut) {
            if (stored <= 0 || storedId == null || !storedId.equals(template.id()) || requestedAmount <= 0) return 0;
            int take = (int) Math.min(stored, requestedAmount);
            stored -= take;
            if (stored <= 0) {
                stored = 0;
                storedId = null;
            }
            extractedOut.add(new TestStack(template.id(), take));
            return take;
        }

        long stored() { return stored; }
        @Nullable String storedId() { return storedId; }
    }

    private static final class FakeChestEndpoint implements AdjacentStorageBridge.GenericEndpoint<TestStack> {
        private final TestStack[] slots;

        FakeChestEndpoint(int size) {
            this.slots = new TestStack[size];
        }

        @Override public StorageEndpoint.EndpointKind kind() { return StorageEndpoint.EndpointKind.SLIMEFUN_CHEST; }

        @Override
        public int usedSlots() {
            int used = 0;
            for (TestStack s : slots) if (s != null && !s.isEmpty()) used++;
            return used;
        }

        @Override public int totalSlots() { return slots.length; }
        @Override public boolean isEmptyBulk() { return false; }
        @Override public boolean matchesNonEmptyBulk(TestStack candidate) { return false; }

        @Override
        public @Nullable TestStack insertIntoExisting(TestStack remaining) {
            int rem = remaining.amount();
            for (int i = 0; i < slots.length && rem > 0; i++) {
                TestStack s = slots[i];
                if (s != null && s.id().equals(remaining.id()) && s.amount() < 64) {
                    int add = Math.min(64 - s.amount(), rem);
                    slots[i] = new TestStack(s.id(), s.amount() + add);
                    rem -= add;
                }
            }
            return rem <= 0 ? null : new TestStack(remaining.id(), rem);
        }

        @Override
        public @Nullable TestStack insertIntoEmpty(TestStack remaining) {
            int rem = remaining.amount();
            for (int i = 0; i < slots.length && rem > 0; i++) {
                if (slots[i] == null) {
                    int add = Math.min(64, rem);
                    slots[i] = new TestStack(remaining.id(), add);
                    rem -= add;
                }
            }
            return rem <= 0 ? null : new TestStack(remaining.id(), rem);
        }

        @Override
        public Map<TestStack, Long> snapshotItems() {
            Map<TestStack, Long> map = new LinkedHashMap<>();
            for (TestStack s : slots) {
                if (s != null && !s.isEmpty()) {
                    map.merge(new TestStack(s.id(), 1), (long) s.amount(), Long::sum);
                }
            }
            return map;
        }

        @Override
        public int extract(TestStack template, int requestedAmount, List<TestStack> extractedOut) {
            int rem = requestedAmount;
            int got = 0;
            for (int i = 0; i < slots.length && rem > 0; i++) {
                TestStack s = slots[i];
                if (s != null && s.id().equals(template.id())) {
                    int take = Math.min(s.amount(), rem);
                    int left = s.amount() - take;
                    slots[i] = left > 0 ? new TestStack(s.id(), left) : null;
                    extractedOut.add(new TestStack(template.id(), take));
                    rem -= take;
                    got += take;
                }
            }
            return got;
        }
    }

    @Test
    void prioritizesMatchingBulkBarrelThenChestAndNeverVoidsOverflow() {
        FakeBulkEndpoint emptyBarrel = new FakeBulkEndpoint(null, 0, 1000);
        FakeBulkEndpoint cobbleBarrel = new FakeBulkEndpoint("COBBLESTONE", 990, 1000);
        FakeChestEndpoint chest = new FakeChestEndpoint(2);

        // 推入 25 個圓石：先填滿 cobbleBarrel 的 10 格安全餘量（絕不觸發虛空銷毀），溢出 15 個自動流進多格箱，絕不污染 emptyBarrel！
        TestStack left = AdjacentStorageBridge.distributeFourPhase(
                List.of(emptyBarrel, cobbleBarrel, chest),
                new TestStack("COBBLESTONE", 25),
                s -> s == null || s.isEmpty(),
                true
        );
        assertNull(left);
        assertEquals(1000L, cobbleBarrel.stored());
        assertEquals(0L, emptyBarrel.stored());
        assertEquals(1, chest.usedSlots());

        // 若多格箱滿了才回退進空大桶
        chest.insertIntoEmpty(new TestStack("DIRT", 64));
        TestStack left2 = AdjacentStorageBridge.distributeFourPhase(
                List.of(emptyBarrel, cobbleBarrel, chest),
                new TestStack("GRAVEL", 32),
                s -> s == null || s.isEmpty(),
                true
        );
        assertNull(left2);
        assertEquals("GRAVEL", emptyBarrel.storedId());
        assertEquals(32L, emptyBarrel.stored());
    }

    @Test
    void pullsSafelyAndReturnsUnacceptedLeftoverWithoutLoss() {
        FakeBulkEndpoint barrel = new FakeBulkEndpoint("IRON_ORE", 50, 1000);

        // 要求抽 20 個，但機器只吃下 7 個並退回 13 個 -> 桶內應精準保留 43 個，零吞物
        int accepted = AdjacentStorageBridge.pullAndReinsertLeftover(
                barrel,
                tpl -> "IRON_ORE".equals(tpl.id()) ? 20 : 0,
                pulled -> {
                    int eat = Math.min(7, pulled.amount());
                    int rem = pulled.amount() - eat;
                    return rem > 0 ? new TestStack(pulled.id(), rem) : null;
                },
                s -> s == null || s.isEmpty(),
                s -> s == null ? 0 : s.amount()
        );
        assertEquals(7, accepted);
        assertEquals(43L, barrel.stored());
    }

    @Test
    void checksAcceptabilityAccuratelyForFullAndMatchingBulkBarrels() {
        FakeBulkEndpoint fullCobble = new FakeBulkEndpoint("COBBLESTONE", 100, 100);
        assertFalse(AdjacentStorageBridge.canAnyGenericEndpointAccept(
                List.of(fullCobble),
                List.of(new TestStack("COBBLESTONE", 1)),
                s -> s == null || s.isEmpty(),
                true
        ));

        FakeBulkEndpoint partialCobble = new FakeBulkEndpoint("COBBLESTONE", 90, 100);
        assertTrue(AdjacentStorageBridge.canAnyGenericEndpointAccept(
                List.of(partialCobble),
                List.of(new TestStack("COBBLESTONE", 1)),
                s -> s == null || s.isEmpty(),
                false
        ));
        assertFalse(AdjacentStorageBridge.canAnyGenericEndpointAccept(
                List.of(partialCobble),
                List.of(new TestStack("SAND", 1)),
                s -> s == null || s.isEmpty(),
                false
        ));
    }
}
