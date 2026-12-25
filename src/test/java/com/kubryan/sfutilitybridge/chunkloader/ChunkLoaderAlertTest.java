package com.kubryan.sfutilitybridge.chunkloader;

import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.AlertTransition;
import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderManager.FuelAlertState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 區塊加載器低燃料／耗盡自動預警狀態機離線單元測試。
 */
class ChunkLoaderAlertTest {

    @Test
    void initialStateReflectsFuelLevelWithoutFiringStartupBurst() {
        assertEquals(FuelAlertState.DEPLETED_WARNED, ChunkLoaderManager.initialAlertState(0.0, 1800.0));
        assertEquals(FuelAlertState.LOW_WARNED, ChunkLoaderManager.initialAlertState(600.0, 1800.0));
        assertEquals(FuelAlertState.NORMAL, ChunkLoaderManager.initialAlertState(3600.0, 1800.0));
    }

    @Test
    void transitionsFireOnceAndRearmWithHysteresis() {
        double threshold = 1800.0;

        // Normal -> drops below threshold -> fires LOW_FUEL once
        assertEquals(AlertTransition.LOW_FUEL,
                ChunkLoaderManager.evaluateFuelAlertTransition(FuelAlertState.NORMAL, 1799.0, threshold));
        FuelAlertState state = ChunkLoaderManager.nextAlertState(FuelAlertState.NORMAL, 1799.0, threshold);
        assertEquals(FuelAlertState.LOW_WARNED, state);

        // Staying below threshold does NOT spam LOW_FUEL
        assertEquals(AlertTransition.NONE,
                ChunkLoaderManager.evaluateFuelAlertTransition(state, 900.0, threshold));

        // Refilling slightly above threshold (within 1.25x hysteresis) stays LOW_WARNED to prevent flapping
        state = ChunkLoaderManager.nextAlertState(state, 1900.0, threshold);
        assertEquals(FuelAlertState.LOW_WARNED, state);

        // Refilling past 1.25x re-arms to NORMAL
        state = ChunkLoaderManager.nextAlertState(state, 2250.0, threshold);
        assertEquals(FuelAlertState.NORMAL, state);

        // Dropping to 0 fires DEPLETED once
        assertEquals(AlertTransition.DEPLETED,
                ChunkLoaderManager.evaluateFuelAlertTransition(FuelAlertState.LOW_WARNED, 0.0, threshold));
        state = ChunkLoaderManager.nextAlertState(FuelAlertState.LOW_WARNED, 0.0, threshold);
        assertEquals(FuelAlertState.DEPLETED_WARNED, state);

        // Staying at 0 does NOT spam DEPLETED
        assertEquals(AlertTransition.NONE,
                ChunkLoaderManager.evaluateFuelAlertTransition(state, 0.0, threshold));

        // Refilling from depleted past threshold re-arms immediately to NORMAL
        state = ChunkLoaderManager.nextAlertState(state, 2000.0, threshold);
        assertEquals(FuelAlertState.NORMAL, state);
    }
}
