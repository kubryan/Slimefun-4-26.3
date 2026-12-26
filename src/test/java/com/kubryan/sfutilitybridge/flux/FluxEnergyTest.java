package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.flux.FluxAllocationEngine.NodeRequest;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxAccessMode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxColor;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;
import com.kubryan.sfutilitybridge.flux.FluxModels.PasswordHasher;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 離線單元測試：驗證通量無線電力之優先級分配、強制總控制台狀態機、權限密碼模型與 HUD 格式化。
 */
class FluxEnergyTest {

    @Test
    void priorityAllocationFillsHighPriorityFirstAndFairSharesTies() {
        List<NodeRequest> requests = List.of(
                new NodeRequest("w:high", 50, 600, 1000),
                new NodeRequest("w:midA", 0, 500, 1000),
                new NodeRequest("w:midB", 0, 500, 1000),
                new NodeRequest("w:low", -20, 400, 1000)
        );

        // 總預算 1000 J：high 先拿滿 600 J；剩餘 400 J 由 midA / midB 平分各 200 J；low 拿 0 J
        Map<String, Integer> alloc = FluxAllocationEngine.allocateByPriority(requests, 1000L);
        assertEquals(600, alloc.getOrDefault("w:high", 0));
        assertEquals(200, alloc.getOrDefault("w:midA", 0));
        assertEquals(200, alloc.getOrDefault("w:midB", 0));
        assertEquals(0, alloc.getOrDefault("w:low", 0));

        long sum = alloc.values().stream().mapToLong(Integer::longValue).sum();
        assertTrue(sum <= 1000L, "總發放量不可超出可用電量預算");
    }

    @Test
    void proportionalFairShareDistributesOddRemainderWithoutDuplication() {
        List<NodeRequest> requests = List.of(
                new NodeRequest("w:a", 10, 100, 1000),
                new NodeRequest("w:b", 10, 100, 1000),
                new NodeRequest("w:c", 10, 100, 1000)
        );
        // 100 J 分給 3 台同級等需求節點：34 + 33 + 33 = 100 J，零誤差零刷電
        Map<String, Integer> alloc = FluxAllocationEngine.allocateByPriority(requests, 100L);
        assertEquals(34, alloc.get("w:a"));
        assertEquals(33, alloc.get("w:b"));
        assertEquals(33, alloc.get("w:c"));
        assertEquals(100, alloc.values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void transferLimitCapsEachNodeRequest() {
        assertEquals(16384, FluxAllocationEngine.resolveEffectiveLimit(0, 16384));
        assertEquals(2048, FluxAllocationEngine.resolveEffectiveLimit(2048, 16384));
        assertEquals(4096, FluxAllocationEngine.resolveEffectiveLimit(99999, 4096));

        List<NodeRequest> requests = List.of(
                new NodeRequest("w:capped", 0, 10000, 512)
        );
        Map<String, Integer> alloc = FluxAllocationEngine.allocateByPriority(requests, 50000L);
        assertEquals(512, alloc.get("w:capped"));
    }

    @Test
    void mandatoryControllerRuntimeStateTransitionsCorrectly() {
        UUID owner = UUID.randomUUID();
        FluxNetwork net = new FluxNetwork(
                UUID.randomUUID(), owner, "Steve", "主基地紅網", FluxColor.RED,
                FluxAccessMode.PRIVATE, null, 120_000L, null, true, List.of(), 0L
        );

        // 未綁定總控制台 → NO_CONTROLLER
        assertEquals(NetworkRuntimeState.NO_CONTROLLER,
                FluxAllocationEngine.evaluateRuntimeState(net, false, false));
        assertFalse(FluxAllocationEngine.evaluateRuntimeState(net, false, false).isOperational());

        // 綁定總控制台且總開關開啟（不要求區塊載入）→ ACTIVE
        net.setControllerBlockKey("world:10,64,20");
        assertEquals(NetworkRuntimeState.ACTIVE,
                FluxAllocationEngine.evaluateRuntimeState(net, false, false));

        // 若管理員開啟 requireControllerChunkLoaded 且未載入 → CONTROLLER_UNLOADED
        assertEquals(NetworkRuntimeState.CONTROLLER_UNLOADED,
                FluxAllocationEngine.evaluateRuntimeState(net, true, false));
        assertEquals(NetworkRuntimeState.ACTIVE,
                FluxAllocationEngine.evaluateRuntimeState(net, true, true));

        // 關閉總開關 → DISABLED
        net.setControllerEnabled(false);
        assertEquals(NetworkRuntimeState.DISABLED,
                FluxAllocationEngine.evaluateRuntimeState(net, false, true));
    }

    @Test
    void accessControlAndSaltedPasswordHashingWorkCorrectly() {
        UUID owner = UUID.randomUUID();
        UUID teammate = UUID.randomUUID();
        UUID invited = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        String hash = PasswordHasher.hash("mySecret42");
        assertNotNull(hash);
        assertNotEquals("mySecret42", hash);
        assertTrue(PasswordHasher.verify("mySecret42", hash));
        assertFalse(PasswordHasher.verify("wrongPass", hash));

        FluxNetwork net = new FluxNetwork(
                UUID.randomUUID(), owner, "Owner", "工廠網", FluxColor.CYAN,
                FluxAccessMode.PRIVATE, hash, 0L, "world:0,64,0", true, List.of(invited), 0L
        );

        // PRIVATE 模式：僅擁有者、管理員與授權成員可存取
        assertTrue(FluxAllocationEngine.canAccessNetwork(net, owner, false, false));
        assertTrue(FluxAllocationEngine.canAccessNetwork(net, invited, false, false));
        assertTrue(FluxAllocationEngine.canAccessNetwork(net, stranger, true, false));
        assertFalse(FluxAllocationEngine.canAccessNetwork(net, teammate, false, true));
        assertFalse(FluxAllocationEngine.canManageNetwork(net, invited, false));
        assertTrue(FluxAllocationEngine.canManageNetwork(net, owner, false));

        // SQUAD 模式：同小隊即時生效，退隊即撤權
        net.setAccessMode(FluxAccessMode.SQUAD);
        assertTrue(FluxAllocationEngine.canAccessNetwork(net, teammate, false, true));
        assertFalse(FluxAllocationEngine.canAccessNetwork(net, teammate, false, false));
    }

    @Test
    void jadeHudFormatsControllerPlugPointAndLoopWarning() {
        UUID owner = UUID.randomUUID();
        UUID netId = UUID.randomUUID();
        FluxNetwork net = new FluxNetwork(
                netId, owner, "Steve", "主基地紅網", FluxColor.RED,
                FluxAccessMode.PRIVATE, null, 250_000L, "world:0,64,0", true, List.of(), 0L
        );
        net.recordTickFlow(6_000L, 4_000L, 2.0);

        FluxNode ctrl = new FluxNode("world:0,64,0", "world", 0, 64, 0,
                FluxNodeType.CONTROLLER, owner, netId, "主控", true, 0, 0);
        String ctrlHud = JadeHudManager.formatFluxHudSuffix(ctrl, net, NetworkRuntimeState.ACTIVE, 500_000L);
        assertTrue(ctrlHud.contains("主基地紅網"));
        assertTrue(ctrlHud.contains("運作中"));
        assertTrue(ctrlHud.contains("250.0K J"));

        FluxNode point = new FluxNode("world:50,64,50", "world", 50, 64, 50,
                FluxNodeType.POINT, owner, netId, "電爐直充", true, 10, 0);
        point.setDirectChargeMode(true);
        point.recordTickTransfer(2_100, 2.0);
        String pointHud = JadeHudManager.formatFluxHudSuffix(point, net, NetworkRuntimeState.ACTIVE, 500_000L);
        assertTrue(pointHud.contains("直充"));
        assertTrue(pointHud.contains("4.2K J/s"));

        // 同能源網迴路警告優先顯示
        point.setLoopWarning(true);
        String loopHud = JadeHudManager.formatFluxHudSuffix(point, net, NetworkRuntimeState.ACTIVE, 500_000L);
        assertTrue(loopHud.contains("同網迴路"));

        // Plug 單機 6 面直抽 HUD 標記與終局高通量檔位（適配 InfinityExpansion 120K J/sf-tick 反應爐）
        FluxNode plug = new FluxNode("world:10,64,10", "world", 10, 64, 10,
                FluxNodeType.PLUG, owner, netId, "無盡反應爐直抽", true, 50, 0);
        plug.setDirectChargeMode(true);
        plug.recordTickTransfer(120_000, 2.0);
        String plugHud = JadeHudManager.formatFluxHudSuffix(plug, net, NetworkRuntimeState.ACTIVE, 5_000_000L);
        assertTrue(plugHud.contains("直抽"));
        assertTrue(plugHud.contains("240.0K J/s"));

        // 驗證終局 131,072 檔位存在且單節點可完整承接 120K J/sf-tick
        assertTrue(java.util.Arrays.stream(FluxModels.TRANSFER_LIMIT_PRESETS).anyMatch(v -> v == 131072));
        Map<String, Integer> reactorAlloc = FluxAllocationEngine.allocateByPriority(
                List.of(new NodeRequest("w:reactor", 100, 120_000, FluxAllocationEngine.resolveEffectiveLimit(0, 131_072))),
                5_000_000L
        );
        assertEquals(120_000, reactorAlloc.get("w:reactor"));
    }
}
