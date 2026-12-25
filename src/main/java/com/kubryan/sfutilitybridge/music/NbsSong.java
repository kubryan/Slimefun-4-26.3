package com.kubryan.sfutilitybridge.music;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 已解析的 NBS（Note Block Studio / OpenNBS v0–v5）樂譜不可變模型。
 */
public record NbsSong(
        int version,
        String title,
        String author,
        float tempoTicksPerSecond,
        int lengthTicks,
        boolean loop,
        int loopStartTick,
        int[] layerVolumes,
        Map<Integer, List<NbsNote>> notesByTick
) {

    public record NbsNote(int layer, int instrument, int key, int velocity, int pitchOffset) {
    }

    public NbsSong {
        tempoTicksPerSecond = Math.max(0.25f, Math.min(40.0f, tempoTicksPerSecond));
        lengthTicks = Math.max(0, lengthTicks);
        layerVolumes = (layerVolumes != null) ? layerVolumes : new int[0];
        notesByTick = (notesByTick != null) ? Collections.unmodifiableMap(notesByTick) : Map.of();
    }

    public int durationSeconds() {
        if (lengthTicks <= 0 || tempoTicksPerSecond <= 0f) {
            return 0;
        }
        return (int) Math.ceil(lengthTicks / tempoTicksPerSecond);
    }

    public int layerVolume(int layerIndex) {
        if (layerIndex < 0 || layerIndex >= layerVolumes.length) {
            return 100;
        }
        return Math.clamp(layerVolumes[layerIndex], 0, 100);
    }
}
