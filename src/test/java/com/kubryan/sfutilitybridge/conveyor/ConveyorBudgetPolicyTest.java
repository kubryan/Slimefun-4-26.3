package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BeltCandidate;
import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BudgetDecision;
import com.kubryan.sfutilitybridge.conveyor.ConveyorBudgetPolicy.BudgetTier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConveyorBudgetPolicyTest {

    @Test
    void prioritizesRecentlyFlowingBeltsThenNearestPlayerWhenEntityCapReached() {
        long now = 5000L;
        long window = 60L * 20L; // 60 秒 = 1200 ticks

        // 1. 較遠但 5 秒前剛有流量 => 第一優先保留 FULL
        BeltCandidate flowingFar = new BeltCandidate("belt-flow-far", now - 100L, 40.0 * 40.0, 25, 5);
        // 2. 較近且 30 秒前有流量 => 第二優先保留 FULL
        BeltCandidate flowingOlder = new BeltCandidate("belt-flow-older", now - 600L, 5.0 * 5.0, 25, 5);
        // 3. 很近但空轉（超過 60 秒無流量）=> 第三順位
        BeltCandidate idleNear = new BeltCandidate("belt-idle-near", now - 2000L, 3.0 * 3.0, 25, 5);
        // 4. 較遠且空轉 => 最後順位
        BeltCandidate idleFar = new BeltCandidate("belt-idle-far", -1L, 35.0 * 35.0, 25, 5);

        // 總實體上限設為 80：剛好夠 3 條 FULL (75) + 1 條 DEGRADED (5) = 80
        BudgetDecision decision = ConveyorBudgetPolicy.evaluate(
                List.of(idleFar, idleNear, flowingOlder, flowingFar),
                now, window, 80, 80
        );

        assertEquals(BudgetTier.FULL, decision.tiers().get("belt-flow-far"));
        assertEquals(BudgetTier.FULL, decision.tiers().get("belt-flow-older"));
        assertEquals(BudgetTier.FULL, decision.tiers().get("belt-idle-near"));
        assertEquals(BudgetTier.DEGRADED_BASE_ONLY, decision.tiers().get("belt-idle-far"));
        assertEquals(3, decision.fullBeltCount());
        assertEquals(1, decision.degradedBeltCount());
    }

    @Test
    void enforcesMaxActiveBeltsEvenWhenEntityBudgetRemains() {
        long now = 2000L;
        long window = 1200L;
        List<BeltCandidate> candidates = List.of(
                new BeltCandidate("b1", now - 10L, 100.0, 10, 2),
                new BeltCandidate("b2", -1L, 16.0, 10, 2),
                new BeltCandidate("b3", -1L, 400.0, 10, 2)
        );

        BudgetDecision decision = ConveyorBudgetPolicy.evaluate(candidates, now, window, 2, 1500);
        assertEquals(BudgetTier.FULL, decision.tiers().get("b1"));
        assertEquals(BudgetTier.FULL, decision.tiers().get("b2"));
        assertEquals(BudgetTier.DEGRADED_BASE_ONLY, decision.tiers().get("b3"));
        assertEquals(2, decision.fullBeltCount());
        assertEquals(1, decision.degradedBeltCount());
    }
}
